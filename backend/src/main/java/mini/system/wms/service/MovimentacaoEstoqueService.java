package mini.system.wms.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import mini.system.wms.entity.MovimentacaoEstoque;
import mini.system.wms.api.dto.movimentacao.MovimentacaoResponse;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.exception.SaldoInsuficienteException;
import mini.system.wms.integracao.IntegracaoEventos;
import mini.system.wms.integracao.IntegracaoTipos.Evento;
import mini.system.wms.repository.MovimentacaoEstoqueRepository;
import mini.system.wms.repository.ProdutoRepository;

/**
 * Único ponto de passagem (chokepoint) para alterações de saldo. Cada método
 * mutante: (a) trava a linha do Produto com lock pessimista (PESSIMISTIC_WRITE);
 * (b) valida o invariante de saldo (FR-4/A-1) — ENTRADA/LIBERACAO sempre
 * permitidas, RESERVA bloqueada se deixaria {@code saldoDisponivel < 0}, SAIDA
 * bloqueada se deixaria {@code saldoFisico < 0}; (c) atualiza os saldos
 * denormalizados; (d) grava a linha append-only do livro-razão; (e) para RESERVA
 * e SAIDA, avalia o alerta de estoque baixo com o disponível antes/depois.
 *
 * <p>O helper {@link #lockProdutos(List)} é a defesa primária contra deadlock
 * (MEDIUM-1): travar ids distintos em ordem crescente antes de qualquer mutação.
 */
@ApplicationScoped
public class MovimentacaoEstoqueService {

    private final ProdutoRepository produtoRepository;
    private final MovimentacaoEstoqueRepository movimentacaoRepository;
    private final AlertaEstoqueService alertaService;
    @Inject IntegracaoEventos integracoes;
    @Inject EnderecamentoService enderecamento;
    @Inject LoteEstoqueService lotes;

    public MovimentacaoEstoqueService(ProdutoRepository produtoRepository,
            MovimentacaoEstoqueRepository movimentacaoRepository,
            AlertaEstoqueService alertaService) {
        this.produtoRepository = produtoRepository;
        this.movimentacaoRepository = movimentacaoRepository;
        this.alertaService = alertaService;
    }

    /**
     * Trava, em ordem crescente de id (sem duplicatas), cada Produto indicado —
     * mecanismo determinístico de prevenção de deadlock (MEDIUM-1). Operações
     * multi-item (FEAT-003) devem chamar este helper antes de qualquer alteração
     * de saldo. Retorna os produtos travados. Id inexistente -> 404.
     */
    @Transactional
    public List<Produto> lockProdutos(List<Long> produtoIds) {
        List<Produto> travados = new ArrayList<>();
        produtoIds.stream()
                .distinct()
                .sorted()
                .forEach(id -> {
                    Produto produto = lock(id);
                    produtoRepository.recarregarTravado(produto);
                    travados.add(produto);
                });
        return travados;
    }

    /**
     * Registra uma ENTRADA (ex.: confirmação de recebimento, estorno de SAIDA).
     * Sempre permitida: adicionar estoque nunca viola o invariante.
     */
    @Transactional
    public MovimentacaoEstoque registrarEntrada(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao) {
        return registrarEntrada(produtoId, quantidade, origemTipo, origemId, origemNumero,
                observacao, UUID.randomUUID());
    }

    /**
     * Sobrecarga que agrupa a movimentação na transação de negócio informada
     * (todas as movimentações de uma mesma operação compartilham o
     * {@code transacaoId}).
     */
    @Transactional
    public MovimentacaoEstoque registrarEntrada(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao,
            UUID transacaoId) {
        Produto produto = lock(produtoId);
        if (produto.controlaLote) {
            if (origemTipo != OrigemDocumento.PEDIDO) throw exigirLote();
            lotes.restaurar(origemId, produto.id, quantidade, null, "SAIDA_PEDIDO", "ESTORNO_PEDIDO");
        }
        BigDecimal custo = origemTipo == OrigemDocumento.PEDIDO
                ? custoDaSaida(produto, origemTipo, origemId) : produto.custoMedioUnitario;
        return entrada(produto, quantidade, custo, origemTipo, origemId, origemNumero, observacao, transacaoId);
    }

    @Transactional
    public void registrarRecebimento(Long produtoId, int quantidade, BigDecimal custoUnitario,
            Long recebimentoId, String notaFiscal, String observacao, UUID transacaoId) {
        registrarRecebimento(produtoId, quantidade, custoUnitario, recebimentoId, notaFiscal, observacao, transacaoId, null, null);
    }

    @Transactional
    public void registrarRecebimento(Long produtoId, int quantidade, BigDecimal custoUnitario, Long recebimentoId,
            String notaFiscal, String observacao, UUID transacaoId, String codigoLote, java.time.LocalDate validade) {
        Produto produto = lock(produtoId);
        LoteEstoqueService.validarRastreio(produto.controlaLote, codigoLote, validade);
        if (produto.controlaLote) lotes.receber(produto.id, codigoLote, validade, quantidade, recebimentoId);
        entrada(produto, quantidade, custoUnitario, OrigemDocumento.RECEBIMENTO, recebimentoId,
                notaFiscal, observacao, transacaoId);
    }

    @Transactional
    public void registrarAjusteDeLote(Long produtoId, long saldoId, int diferenca, Long documento, String observacao) {
        if (diferenca == 0) return;
        var produto = lock(produtoId);
        lotes.alterarRastreado(produtoId, saldoId, diferenca, "AJUSTE", documento, null, false, true);
        if (diferenca > 0) {
            entrada(produto, diferenca, produto.custoMedioUnitario, OrigemDocumento.AJUSTE, documento,
                    documento.toString(), observacao, UUID.randomUUID());
        } else {
            saida(produtoId, -diferenca, OrigemDocumento.AJUSTE, documento,
                    documento.toString(), observacao, UUID.randomUUID(), null, true);
        }
    }

    @Transactional
    public void retirarLote(Long produtoId, long saldoId, int quantidade, OrigemDocumento origem, Long documento,
            String observacao) {
        lock(produtoId);
        lotes.alterarRastreado(produtoId, saldoId, -quantidade, origem == OrigemDocumento.AVARIA ? "QUARENTENA_AVARIA"
                : "ENVIO_TRANSFERENCIA", documento, null, origem == OrigemDocumento.TRANSFERENCIA, true);
        saida(produtoId, quantidade, origem, documento, documento.toString(), observacao, UUID.randomUUID(), null, true);
    }

    @Transactional
    public void reintegrarLote(Long produtoId, long saldoId, int quantidade, Long documento, boolean avaria) {
        var produto = lock(produtoId);
        var origem = avaria ? OrigemDocumento.AVARIA : OrigemDocumento.DEVOLUCAO;
        lotes.alterarRastreado(produtoId, saldoId, quantidade, avaria ? "REINTEGRACAO_AVARIA"
                : "REINTEGRACAO_DEVOLUCAO", documento, null, true, avaria);
        entrada(produto, quantidade, produto.custoMedioUnitario, origem, documento, documento.toString(),
                "Reintegração após conferência da quarentena", UUID.randomUUID());
    }

    @Transactional
    public void receberTransferencia(Long produtoId, int quantidade, BigDecimal custo, long documento,
            String codigoLote, java.time.LocalDate validade) {
        var produto = lock(produtoId);
        LoteEstoqueService.validarRastreio(produto.controlaLote, codigoLote, validade);
        if (produto.controlaLote) {
            lotes.receberEmPosicao(produtoId, codigoLote, validade, null, quantidade, "RECEBIMENTO_TRANSFERENCIA", documento);
        }
        entrada(produto, quantidade, custo, OrigemDocumento.TRANSFERENCIA, documento, Long.toString(documento),
                "Recebimento de transferência", UUID.randomUUID());
    }

    private MovimentacaoEstoque entrada(Produto produto, int quantidade, BigDecimal custo,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao, UUID transacaoId) {
        acrescentar(produto, quantidade, custo);
        MovimentacaoEstoque mov = gravar(produto, TipoMovimentacao.ENTRADA, quantidade, origemTipo, origemId,
                origemNumero, observacao, transacaoId);
        mov.custoUnitario = custo;
        return mov;
    }

    void registrarSaldoInicial(Long produtoId, int quantidade, BigDecimal custo, Long endereco,
            String lote, java.time.LocalDate validade, UUID transacao) {
        var produto = lock(produtoId);
        LoteEstoqueService.validarRastreio(produto.controlaLote, lote, validade);
        if (produto.controlaLote) {
            lotes.receberEmPosicao(produto.id, lote, validade, endereco, quantidade, "CARGA_INICIAL", null);
        } else if (endereco != null) {
            enderecamento.ajustar(produto.id, endereco, quantidade, "Carga inicial de estoque");
        }
        entrada(produto, quantidade, custo, OrigemDocumento.AJUSTE, null, "CARGA-INICIAL", "Carga inicial de estoque", transacao);
    }

    /**
     * Registra uma RESERVA. Bloqueada (SaldoInsuficienteException, 422) se
     * deixaria o saldo disponível negativo; nada é persistido nesse caso.
     */
    @Transactional
    public MovimentacaoEstoque registrarReserva(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao) {
        return registrarReserva(produtoId, quantidade, origemTipo, origemId, origemNumero,
                observacao, UUID.randomUUID());
    }

    /**
     * Sobrecarga que agrupa a movimentação na transação de negócio informada.
     */
    @Transactional
    public MovimentacaoEstoque registrarReserva(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao,
            UUID transacaoId) {
        Produto produto = lock(produtoId);
        int dispAntes = produto.saldoFisico - produto.saldoReservado;
        if (dispAntes - quantidade < 0) {
            throw new SaldoInsuficienteException(
                    "Saldo disponível insuficiente para reserva do produto " + produto.codigo
                            + " (disponível " + dispAntes + ", solicitado " + quantidade + ")");
        }
        if (origemTipo == OrigemDocumento.PEDIDO) {
            if (produto.controlaLote) lotes.reservar(origemId, produto.id, quantidade);
            else if (enderecamento != null) enderecamento.reservar(origemId, produto.id, quantidade);
        }
        produto.saldoReservado += quantidade;
        MovimentacaoEstoque mov = gravar(produto, TipoMovimentacao.RESERVA, quantidade,
                origemTipo, origemId, origemNumero, observacao, transacaoId);
        int dispDepois = produto.saldoFisico - produto.saldoReservado;
        alertaService.avaliar(produto, dispAntes, dispDepois);
        return mov;
    }

    /**
     * Registra uma SAIDA. Bloqueada (SaldoInsuficienteException, 422) se deixaria
     * o saldo físico negativo; nada é persistido nesse caso.
     */
    @Transactional
    public MovimentacaoEstoque registrarSaida(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao) {
        return registrarSaida(produtoId, quantidade, origemTipo, origemId, origemNumero,
                observacao, UUID.randomUUID());
    }

    /**
     * Sobrecarga que agrupa a movimentação na transação de negócio informada.
     */
    @Transactional
    public MovimentacaoEstoque registrarSaida(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao,
            UUID transacaoId) {
        return registrarSaida(produtoId, quantidade, origemTipo, origemId, origemNumero, observacao, transacaoId, null);
    }

    @Transactional
    public MovimentacaoEstoque registrarSaida(Long produtoId, int quantidade, OrigemDocumento origemTipo,
            Long origemId, String origemNumero, String observacao, UUID transacaoId, Long enderecoId) {
        return saida(produtoId, quantidade, origemTipo, origemId, origemNumero, observacao, transacaoId, enderecoId, false);
    }

    @Transactional
    public void baixarLote(LoteEstoqueService.Baixa request) {
        long produto = lotes.baixar(request);
        saida(produto, request.quantidade(), OrigemDocumento.AJUSTE, null, null, request.motivo().strip(),
                UUID.randomUUID(), null, true);
    }

    private MovimentacaoEstoque saida(Long produtoId, int quantidade, OrigemDocumento origemTipo,
            Long origemId, String origemNumero, String observacao, UUID transacaoId, Long enderecoId, boolean baixaLote) {
        Produto produto = lock(produtoId);
        int dispAntes = produto.saldoFisico - produto.saldoReservado;
        if (dispAntes < quantidade) {
            throw new SaldoInsuficienteException(
                    "Saldo disponível insuficiente para saída do produto " + produto.codigo
                            + " (disponível " + dispAntes + ", solicitado " + quantidade + ")");
        }
        if (produto.controlaLote) {
            if (origemTipo == OrigemDocumento.PEDIDO) lotes.baixarDireto(origemId, produtoId, quantidade);
            else if (origemTipo != OrigemDocumento.EXPEDICAO && !baixaLote) throw exigirLote();
        } else if (enderecamento != null && enderecoId != null) {
            enderecamento.ajustar(produtoId, enderecoId, -quantidade);
        } else if (enderecamento != null && origemTipo != OrigemDocumento.EXPEDICAO) {
            enderecamento.baixarDisponivel(produto, dispAntes, quantidade, "Baixa de estoque");
        }
        produto.saldoFisico -= quantidade;
        MovimentacaoEstoque mov = gravar(produto, TipoMovimentacao.SAIDA, quantidade,
                origemTipo, origemId, origemNumero, observacao, transacaoId);
        mov.custoUnitario = produto.custoMedioUnitario;
        int dispDepois = produto.saldoFisico - produto.saldoReservado;
        alertaService.avaliar(produto, dispAntes, dispDepois);
        return mov;
    }

    /**
     * Registra uma LIBERACAO_RESERVA (libera unidades reservadas). Sempre
     * permitida: devolver ao disponível nunca viola o invariante.
     */
    @Transactional
    public MovimentacaoEstoque liberarReserva(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao) {
        return liberarReserva(produtoId, quantidade, origemTipo, origemId, origemNumero,
                observacao, UUID.randomUUID());
    }

    /**
     * Sobrecarga que agrupa a movimentação na transação de negócio informada.
     */
    @Transactional
    public MovimentacaoEstoque liberarReserva(Long produtoId, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao,
            UUID transacaoId) {
        Produto produto = lock(produtoId);
        if (produto.saldoReservado < quantidade) {
            throw new ConflictException("A reserva registrada é menor que a quantidade a liberar.");
        }
        produto.saldoReservado -= quantidade;
        return gravar(produto, TipoMovimentacao.LIBERACAO_RESERVA, quantidade,
                origemTipo, origemId, origemNumero, observacao, transacaoId);
    }

    private Produto lock(Long produtoId) {
        Produto produto = produtoRepository.findByIdForUpdate(produtoId);
        if (produto == null) {
            throw new EntityNotFoundException("Produto não encontrado: " + produtoId);
        }
        return produto;
    }

    @Transactional
    public void estornarRecebimento(Long produtoId, int quantidade, Long recebimentoId,
            String observacao, UUID transacaoId) {
        estornarRecebimento(produtoId, quantidade, recebimentoId, null, observacao, transacaoId);
    }

    @Transactional
    public void estornarRecebimento(Long produtoId, int quantidade, Long recebimentoId,
            String notaFiscal, String observacao, UUID transacaoId) {
        estornarRecebimento(produtoId, quantidade, recebimentoId, notaFiscal, observacao, transacaoId, null);
    }

    @Transactional
    public void estornarRecebimento(Long produtoId, int quantidade, Long recebimentoId,
            String notaFiscal, String observacao, UUID transacaoId, BigDecimal custoNota) {
        estornarRecebimento(produtoId, quantidade, recebimentoId, notaFiscal, observacao, transacaoId, custoNota, null);
    }

    @Transactional
    public void estornarRecebimento(Long produtoId, int quantidade, Long recebimentoId,
            String notaFiscal, String observacao, UUID transacaoId, BigDecimal custoNota, String codigoLote) {
        Produto produto = lock(produtoId);
        int disponivel = produto.saldoFisico - produto.saldoReservado;
        if (disponivel < quantidade) {
            throw new SaldoInsuficienteException(
                    "Não há saldo disponível para estornar o produto " + produto.codigo
                            + " (disponível " + disponivel + ", necessário " + quantidade + ").");
        }
        BigDecimal custoEstorno = produto.custoMedioUnitario;
        int saldoAnterior = produto.saldoFisico;
        if (produto.controlaLote) {
            if (codigoLote == null) throw exigirLote();
            lotes.estornarRecebimento(produto.id, codigoLote, quantidade, recebimentoId);
        } else if (enderecamento != null) {
            enderecamento.baixarDisponivel(produto, disponivel, quantidade, "Estorno de recebimento");
        }
        produto.saldoFisico -= quantidade;
        if (custoNota != null && custoEstorno != null && produto.saldoFisico > 0
                && podeReverterCustoDaNota(produtoId, recebimentoId)) {
            BigDecimal restante = valor(custoEstorno, saldoAnterior).subtract(valor(custoNota, quantidade));
            if (restante.signum() >= 0) {
                produto.custoMedioUnitario = restante.divide(BigDecimal.valueOf(produto.saldoFisico), 8, RoundingMode.HALF_UP);
                custoEstorno = custoNota;
            }
        }
        MovimentacaoEstoque mov = gravar(produto, TipoMovimentacao.ESTORNO_RECEBIMENTO, quantidade, OrigemDocumento.RECEBIMENTO,
                recebimentoId, notaFiscal, observacao, transacaoId);
        mov.custoUnitario = custoEstorno;
        alertaService.avaliar(produto, disponivel, disponivel - quantidade);
    }

    @Transactional
    public void estornarExpedicao(Long produtoId, int quantidade, Long expedicaoId,
            String pedidoNumero, String observacao, UUID transacaoId) {
        estornarExpedicao(produtoId, quantidade, expedicaoId, null, pedidoNumero, observacao, transacaoId);
    }

    @Transactional
    public void estornarExpedicao(Long produtoId, int quantidade, Long expedicaoId, Long pedidoId,
            String pedidoNumero, String observacao, UUID transacaoId) {
        Produto produto = lock(produtoId);
        var saida = ultimaSaida(produto.id, OrigemDocumento.EXPEDICAO, expedicaoId);
        if (produto.controlaLote) {
            if (saida != null) lotes.restaurar(expedicaoId, produto.id, quantidade, pedidoId, "EXPEDICAO", "ESTORNO_EXPEDICAO");
            else if (pedidoId != null) lotes.restaurar(pedidoId, produto.id, quantidade, pedidoId, "SAIDA_PEDIDO", "ESTORNO_PEDIDO");
            else throw exigirLote();
        }
        BigDecimal custo = saida != null ? saida.custoUnitario
                : pedidoId == null ? produto.custoMedioUnitario : custoDaSaida(produto, OrigemDocumento.PEDIDO, pedidoId);
        acrescentar(produto, quantidade, custo);
        produto.saldoReservado = somarSaldo(produto.saldoReservado, quantidade);
        MovimentacaoEstoque mov = gravar(produto, TipoMovimentacao.ESTORNO_EXPEDICAO, quantidade, OrigemDocumento.EXPEDICAO,
                expedicaoId, pedidoNumero, observacao, transacaoId);
        mov.custoUnitario = custo;
    }

    private static ConflictException exigirLote() {
        return new ConflictException("A operação precisa identificar o lote para movimentar este produto.");
    }

    private boolean podeReverterCustoDaNota(Long produtoId, Long recebimentoId) {
        var entrada = movimentacaoRepository.find("""
                produto.id = ?1 and origemTipo = 'RECEBIMENTO' and origemId = ?2 and tipo = 'ENTRADA'
                order by id desc
                """, produtoId, recebimentoId).firstResult();
        return entrada != null && entrada.custoUnitario != null
                && movimentacaoRepository.find("produto.id = ?1 and id > ?2 and tipo = 'SAIDA'",
                        produtoId, entrada.id).firstResult() == null;
    }

    private BigDecimal custoDaSaida(Produto produto, OrigemDocumento origem, Long origemId) {
        var saida = ultimaSaida(produto.id, origem, origemId);
        return saida == null ? produto.custoMedioUnitario : saida.custoUnitario;
    }

    private MovimentacaoEstoque ultimaSaida(Long produtoId, OrigemDocumento origem, Long origemId) {
        return movimentacaoRepository.find("""
                produto.id = ?1 and origemTipo = ?2 and origemId = ?3 and tipo = 'SAIDA' order by id desc
                """, produtoId, origem, origemId).firstResult();
    }

    private static void acrescentar(Produto produto, int quantidade, BigDecimal custo) {
        int saldoAnterior = produto.saldoFisico;
        produto.saldoFisico = somarSaldo(saldoAnterior, quantidade);
        if (saldoAnterior == 0) {
            produto.custoMedioUnitario = custo;
        } else if (produto.custoMedioUnitario == null || custo == null) {
            produto.custoMedioUnitario = null;
        } else {
            produto.custoMedioUnitario = valor(produto.custoMedioUnitario, saldoAnterior)
                    .add(valor(custo, quantidade)).divide(BigDecimal.valueOf(produto.saldoFisico), 8, RoundingMode.HALF_UP);
        }
    }

    private static BigDecimal valor(BigDecimal custo, int quantidade) {
        return custo.multiply(BigDecimal.valueOf(quantidade));
    }

    private static int somarSaldo(int saldo, int quantidade) {
        if ((long) saldo + quantidade > Integer.MAX_VALUE) {
            throw new ConflictException("A movimentação ultrapassa o limite de saldo do produto.");
        }
        return saldo + quantidade;
    }

    private MovimentacaoEstoque gravar(Produto produto, TipoMovimentacao tipo, int quantidade,
            OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao,
            UUID transacaoId) {
        MovimentacaoEstoque mov = new MovimentacaoEstoque();
        mov.produto = produto;
        mov.transacaoId = transacaoId;
        mov.tipo = tipo;
        mov.quantidade = quantidade;
        mov.dataHora = LocalDateTime.now();
        mov.origemTipo = origemTipo;
        mov.origemId = origemId;
        mov.origemNumero = origemNumero;
        mov.observacao = observacao;
        movimentacaoRepository.persist(mov);
        if (integracoes != null) integracoes.emitir(Evento.MOVIMENTACAO_ESTOQUE, MovimentacaoResponse.from(mov));
        return mov;
    }
}
