package mini.system.wms.resource;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.entity.Inventario;
import mini.system.wms.entity.Produto;
import mini.system.wms.service.LoteEstoqueService;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.integracao.IntegracaoEventos;
import mini.system.wms.integracao.IntegracaoTipos.Evento;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.MovimentacaoEstoqueService;
import mini.system.wms.service.EnderecamentoService;

@Path("/api/inventarios")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@OperacaoArmazem
@Transactional
public class InventarioResource {
    @jakarta.inject.Inject mini.system.wms.service.CicloInventarioService ciclos;

    public record Contagem(@NotNull Long produtoId, @NotNull @PositiveOrZero Integer quantidade,
            @NotBlank @Size(max = 160) String motivo, Long enderecoId, Long saldoLoteId, Long cicloId) {
        public Contagem(Long produtoId, Integer quantidade, String motivo) {
            this(produtoId, quantidade, motivo, null, null, null);
        }
    }

    public record Registro(Long id, Long produtoId, String produtoCodigo, String produtoNome, String unidade,
            int saldoAnterior, int quantidadeContada, String motivo, String contadoPor, LocalDateTime contadoEm,
            String aprovadoPor, LocalDateTime aprovadoEm, LocalDateTime canceladoEm, Long enderecoId, String codigoLote) {
        static Registro de(Inventario contagem) {
            var produto = contagem.produto;
            return new Registro(contagem.id, produto.id, produto.codigo, produto.nome, produto.unidadeMedida.sigla,
                    contagem.saldoAnterior, contagem.quantidadeContada, contagem.motivo, contagem.contadoPor,
                    contagem.contadoEm, contagem.aprovadoPor, contagem.aprovadoEm, contagem.canceladoEm, contagem.enderecoId, contagem.codigoLote);
        }
    }

    private final EntityManager em;
    private final MovimentacaoEstoqueService estoque;
    private final ArmazemAutenticado autenticado;
    private final IntegracaoEventos integracoes;
    @jakarta.inject.Inject EnderecamentoService enderecamento;
    private final LoteEstoqueService lotes;

    public InventarioResource(EntityManager em, MovimentacaoEstoqueService estoque, ArmazemAutenticado autenticado,
            IntegracaoEventos integracoes, LoteEstoqueService lotes) {
        this.em = em;
        this.estoque = estoque;
        this.autenticado = autenticado;
        this.integracoes = integracoes;
        this.lotes = lotes;
    }

    @GET
    public List<Registro> listar(@QueryParam("pagina") @DefaultValue("0") int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) {
            throw new mini.system.wms.exception.BusinessException("Página inválida.");
        }
        return em.createQuery("""
                select i from Inventario i join fetch i.produto p join fetch p.unidadeMedida
                where i.armazemId = :unidade order by i.id desc
                """, Inventario.class).setParameter("unidade", autenticado.exigirUsuario().armazem.id)
                .setFirstResult(pagina * 50).setMaxResults(50)
                .getResultList().stream().map(Registro::de).toList();
    }

    @GET
    @Path("/{id}")
    public Registro consultar(@PathParam("id") Long id) {
        return Registro.de(buscar(id, LockModeType.NONE));
    }

    @POST
    public Registro contar(@NotNull @Valid Contagem request) {
        var produto = estoque.lockProdutos(List.of(request.produtoId())).getFirst();
        var contagem = new Inventario();
        var usuario = autenticado.exigirUsuario();
        contagem.armazemId = usuario.armazem.id;
        contagem.produto = produto;
        contagem.enderecoId = request.enderecoId();
        contagem.saldoAnterior = produto.saldoFisico;
        var saldoLote = lotes.exigirSaldo(produto.id, request.saldoLoteId(), produto.controlaLote);
        if (saldoLote != null) {
            if (request.enderecoId() != null && !request.enderecoId().equals(saldoLote.enderecoId())) {
                throw new ConflictException("A posição selecionada não corresponde ao lote.");
            }
            contagem.enderecoId = saldoLote.enderecoId();
            contagem.saldoLoteId = saldoLote.saldoId();
            contagem.codigoLote = saldoLote.lote();
            contagem.saldoAnterior = saldoLote.quantidade();
            contagem.ultimaMovimentacaoLoteId = lotes.revisao(saldoLote.saldoId());
        } else if (contagem.enderecoId != null) {
            contagem.saldoAnterior = enderecamento.saldoNoEndereco(produto.id, contagem.enderecoId).quantidade();
            contagem.ultimaMovimentacaoEnderecoId = enderecamento.revisao(produto.id, contagem.enderecoId);
        }
        if (request.cicloId() != null) {
            ciclos.validarContagem(request.cicloId(), produto.id, contagem.enderecoId, contagem.saldoLoteId);
            contagem.cicloId = request.cicloId();
        }
        contagem.quantidadeContada = request.quantidade();
        contagem.motivo = request.motivo().strip();
        contagem.contadoPor = usuario.login;
        contagem.contadoEm = LocalDateTime.now();
        em.persist(contagem);
        Registro registro = Registro.de(contagem);
        integracoes.emitir(Evento.INVENTARIO_CONTADO, registro);
        return registro;
    }

    @POST
    @Path("/{id}/aprovar")
    @Consumes(MediaType.WILDCARD)
    public Registro aprovar(@PathParam("id") Long id) {
        return aprovarComo(id, supervisor());
    }

    Registro aprovarComo(Long id, String login) {
        Inventario contagem = buscar(id, LockModeType.PESSIMISTIC_WRITE);
        if (contagem.aprovadoEm != null) return Registro.de(contagem);
        if (contagem.canceladoEm != null) throw new ConflictException("A contagem foi cancelada.");
        var produto = estoque.lockProdutos(List.of(contagem.produto.id)).getFirst();
        var saldoLote = lotes.exigirSaldo(produto.id, contagem.saldoLoteId, produto.controlaLote);
        String observacao = "Saldo " + contagem.saldoAnterior + " para " + contagem.quantidadeContada
                + " | Aprovação: " + login + " | " + contagem.motivo;
        if (saldoLote != null) {
            if (saldoLote.quantidade() != contagem.saldoAnterior
                    || lotes.revisao(saldoLote.saldoId()) != contagem.ultimaMovimentacaoLoteId) {
                throw new ConflictException("O lote mudou após a contagem. Registre uma nova contagem.");
            }
            exigirReserva(contagem, saldoLote.reservado());
            estoque.registrarAjusteDeLote(produto.id, saldoLote.saldoId(),
                    contagem.quantidadeContada - saldoLote.quantidade(), id, observacao);
        } else {
            ajustarSaldoSemLote(contagem, produto, observacao);
        }
        contagem.aprovadoPor = login;
        contagem.aprovadoEm = LocalDateTime.now();
        if (contagem.cicloId != null) ciclos.agendarProxima(contagem.cicloId);
        Registro registro = Registro.de(contagem);
        integracoes.emitir(Evento.ESTOQUE_AJUSTADO, registro);
        return registro;
    }

    private void ajustarSaldoSemLote(Inventario contagem, Produto produto, String observacao) {
        Long id = contagem.id;
        long movimentacoes = em.createQuery("""
                select count(m) from MovimentacaoEstoque m where m.produto.id = :id
                and m.dataHora >= :contagem and m.tipo not in ('RESERVA', 'LIBERACAO_RESERVA')
                """, Long.class).setParameter("id", produto.id).setParameter("contagem", contagem.contadoEm)
                .getSingleResult();
        var saldoEndereco = contagem.enderecoId == null ? null
                : enderecamento.saldoNoEndereco(produto.id, contagem.enderecoId);
        int saldoAtual = saldoEndereco == null ? produto.saldoFisico : saldoEndereco.quantidade();
        boolean movimentacaoEndereco = saldoEndereco != null
                && enderecamento.revisao(produto.id, contagem.enderecoId) != contagem.ultimaMovimentacaoEnderecoId;
        if (saldoAtual != contagem.saldoAnterior || (saldoEndereco == null && movimentacoes != 0) || movimentacaoEndereco) {
            throw new ConflictException("O estoque mudou após a contagem. Registre uma nova contagem.");
        }
        int reservado = saldoEndereco == null ? produto.saldoReservado : saldoEndereco.reservado();
        exigirReserva(contagem, reservado);
        int diferenca = contagem.quantidadeContada - saldoAtual;
        if (diferenca > 0) {
            estoque.registrarEntrada(produto.id, diferenca, OrigemDocumento.AJUSTE, id, id.toString(), observacao);
            if (saldoEndereco != null) enderecamento.ajustar(produto.id, contagem.enderecoId, diferenca);
        } else if (diferenca < 0) {
            estoque.registrarSaida(produto.id, -diferenca, OrigemDocumento.AJUSTE, id, id.toString(), observacao,
                    java.util.UUID.randomUUID(), contagem.enderecoId);
        }
    }

    private void exigirReserva(Inventario contagem, int reservado) {
        if (reservado > contagem.quantidadeContada) {
            throw new ConflictException("A contagem é menor que a reserva ativa. Resolva a divergência na reserva antes de aprovar.");
        }
    }

    @POST
    @Path("/{id}/cancelar")
    @Consumes(MediaType.WILDCARD)
    public Registro cancelar(@PathParam("id") Long id) {
        supervisor();
        Inventario contagem = buscar(id, LockModeType.PESSIMISTIC_WRITE);
        if (contagem.aprovadoEm != null) throw new ConflictException("A contagem já foi aprovada.");
        if (contagem.canceladoEm == null) contagem.canceladoEm = LocalDateTime.now();
        return Registro.de(contagem);
    }

    private Inventario buscar(Long id, LockModeType bloqueio) {
        var contagem = em.createQuery("""
                from Inventario where id = :id and armazemId = :unidade
                """, Inventario.class).setParameter("id", id)
                .setParameter("unidade", autenticado.exigirUsuario().armazem.id)
                .setLockMode(bloqueio).getSingleResultOrNull();
        if (contagem == null) throw new EntityNotFoundException("Contagem não encontrada.");
        return contagem;
    }

    private String supervisor() {
        var usuario = autenticado.exigirUsuario();
        if (usuario.perfil != PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("A decisão de inventário exige um supervisor desta unidade.");
        }
        return usuario.login;
    }
}
