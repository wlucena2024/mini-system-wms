package mini.system.wms.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import mini.system.wms.entity.Produto;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class EnderecamentoService {
    public record Cadastro(@NotBlank @Size(max = 40) String codigo) {}
    public record Movimentacao(@NotNull Long produtoId, Long origemId, Long destinoId,
            @Positive int quantidade, @NotBlank @Size(max = 160) String motivo) {}
    public record Endereco(long id, String codigo) {}
    public record Saldo(Long enderecoId, String codigo, int quantidade, int reservado) {
        int livre() { return quantidade - reservado; }
    }
    public record Sugestao(long enderecoId, String codigo, int quantidade, int separadas) {}
    public record Movimento(long id, String origem, String destino, int quantidade, String motivo,
            java.time.LocalDateTime ocorridoEm) {}

    private final EntityManager em;
    private final ProdutoRepository produtos;
    private final ArmazemAutenticado autenticado;

    public EnderecamentoService(EntityManager em, ProdutoRepository produtos, ArmazemAutenticado autenticado) {
        this.em = em;
        this.produtos = produtos;
        this.autenticado = autenticado;
    }

    @SuppressWarnings("unchecked")
    public List<Endereco> enderecos() {
        List<Object[]> rows = em.createNativeQuery("select id, codigo from endereco_estoque order by codigo").getResultList();
        return rows.stream().map(r -> new Endereco(id(r[0]), (String) r[1])).toList();
    }

    public Endereco cadastrar(Cadastro cadastro) {
        String codigo = cadastro.codigo().strip().toUpperCase(Locale.ROOT);
        if (!codigo.matches("[A-Z0-9][A-Z0-9._-]{0,39}")) {
            throw new BusinessException("Use letras, números, ponto, hífen ou sublinhado no código do endereço.");
        }
        var rows = em.createNativeQuery("""
                insert into endereco_estoque (codigo) values (:codigo)
                on conflict (armazem_id, codigo) do nothing returning id
                """).setParameter("codigo", codigo).getResultList();
        if (rows.isEmpty()) throw new ConflictException("Já existe um endereço com esse código.");
        return new Endereco(id(rows.getFirst()), codigo);
    }

    public List<Saldo> saldos(Long produtoId) {
        return saldos(produtoId, LockModeType.PESSIMISTIC_READ);
    }

    List<Saldo> saldos(Long produtoId, LockModeType bloqueio) {
        var produto = produtos.findById(produtoId, bloqueio);
        if (produto == null) throw new EntityNotFoundException("Produto não encontrado.");
        var posicoes = saldosInternos(produtoId);
        List<Saldo> resultado = new ArrayList<>(posicoes);
        resultado.addFirst(virtual(produto, posicoes));
        return resultado;
    }

    @SuppressWarnings("unchecked")
    public List<Movimento> historico(Long produtoId) {
        List<Object[]> rows = em.createNativeQuery("""
                select m.id, o.codigo, d.codigo, m.quantidade, m.motivo, m.ocorrido_em
                from movimento_endereco m
                left join endereco_estoque o on o.id = m.origem_id
                left join endereco_estoque d on d.id = m.destino_id
                where m.produto_id = :produto order by m.id desc
                """).setParameter("produto", produtoId).setMaxResults(50).getResultList();
        return rows.stream().map(r -> new Movimento(id(r[0]), (String) r[1], (String) r[2],
                qtd(r[3]), (String) r[4], r[5] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime()
                        : (java.time.LocalDateTime) r[5])).toList();
    }

    public void movimentar(Movimentacao request) {
        if (request.quantidade() <= 0 || java.util.Objects.equals(request.origemId(), request.destinoId())) {
            throw new BusinessException("Informe a quantidade e dois locais diferentes.");
        }
        var produto = produtos.findByIdForUpdate(request.produtoId());
        if (produto == null) throw new EntityNotFoundException("Produto não encontrado.");
        if (produto.controlaLote) throw new ConflictException("Movimente produtos controlados pela tela Lotes e validade.");
        var posicoes = saldosInternos(produto.id);
        var origem = request.origemId() == null ? virtual(produto, posicoes)
                : posicoes.stream().filter(p -> request.origemId().equals(p.enderecoId())).findFirst()
                    .orElseThrow(() -> new ConflictException("O produto não tem saldo no endereço de origem."));
        if (origem.livre() < request.quantidade()) {
            throw new ConflictException("Saldo livre insuficiente no local de origem.");
        }
        if (request.destinoId() != null && em.createNativeQuery("select id from endereco_estoque where id = :id")
                .setParameter("id", request.destinoId()).getResultList().isEmpty()) {
            throw new EntityNotFoundException("Endereço de destino não encontrado.");
        }
        if (request.origemId() != null) alterarSaldo(produto.id, request.origemId(), -request.quantidade());
        if (request.destinoId() != null) alterarSaldo(produto.id, request.destinoId(), request.quantidade());
        gravar(produto.id, request.origemId(), request.destinoId(), request.quantidade(), request.motivo().strip());
    }

    public Saldo saldoNoEndereco(Long produto, Long endereco) {
        String codigo = exigirEndereco(endereco);
        return saldosInternos(produto).stream().filter(s -> endereco.equals(s.enderecoId())).findFirst()
                .orElse(new Saldo(endereco, codigo, 0, 0));
    }

    String exigirEndereco(long endereco) {
        var codigo = em.createNativeQuery("select codigo from endereco_estoque where id = :id")
                .setParameter("id", endereco).getSingleResultOrNull();
        if (codigo == null) throw new EntityNotFoundException("Endereço não encontrado.");
        return (String) codigo;
    }

    public long revisao(Long produto, Long endereco) {
        return id(em.createNativeQuery("""
                select coalesce(max(id), 0) from movimento_endereco
                where produto_id = :produto and (origem_id = :endereco or destino_id = :endereco)
                """).setParameter("produto", produto).setParameter("endereco", endereco).getSingleResult());
    }

    public void ajustar(Long produto, Long endereco, int diferenca) {
        ajustar(produto, endereco, diferenca, "Contagem de inventário aprovada");
    }

    void ajustar(Long produto, Long endereco, int diferenca, String motivo) {
        if (diferenca == 0) return;
        alterarSaldo(produto, endereco, diferenca);
        gravar(produto, diferenca < 0 ? endereco : null, diferenca > 0 ? endereco : null,
                Math.abs(diferenca), motivo);
    }

    // Chamadas pelo livro-razão enquanto o produto está bloqueado.
    void reservar(Long pedidoId, Long produtoId, int quantidade) {
        int restante = quantidade;
        for (var saldo : saldosInternos(produtoId)) {
            int reservado = Math.min(restante, saldo.livre());
            if (reservado == 0) continue;
            em.createNativeQuery("""
                    insert into reserva_endereco (pedido_id, produto_id, endereco_id, quantidade)
                    values (:pedido, :produto, :endereco, :quantidade)
                    on conflict (armazem_id, pedido_id, produto_id, endereco_id) do update
                    set quantidade = reserva_endereco.quantidade + excluded.quantidade
                    """).setParameter("pedido", pedidoId).setParameter("produto", produtoId)
                    .setParameter("endereco", saldo.enderecoId()).setParameter("quantidade", reservado).executeUpdate();
            restante -= reservado;
            if (restante == 0) break;
        }
    }

    public void cancelarReserva(Long pedidoId) {
        em.createNativeQuery("delete from reserva_endereco where pedido_id = :pedido")
                .setParameter("pedido", pedidoId).executeUpdate();
    }

    public void ajustarReservaParcial(Long pedidoId) {
        em.createNativeQuery("""
                delete from reserva_endereco r where r.pedido_id = :pedido and not exists (
                    select 1 from leitura_saida l where l.pedido_id = r.pedido_id and l.produto_id = r.produto_id
                        and l.endereco_id = r.endereco_id and l.etapa = 'SEPARACAO')
                """).setParameter("pedido", pedidoId).executeUpdate();
        em.createNativeQuery("""
                update reserva_endereco r set quantidade = (
                    select sum(l.quantidade) from leitura_saida l where l.pedido_id = r.pedido_id
                        and l.produto_id = r.produto_id and l.endereco_id = r.endereco_id and l.etapa = 'SEPARACAO')
                where r.pedido_id = :pedido
                """).setParameter("pedido", pedidoId).executeUpdate();
    }

    @SuppressWarnings("unchecked")
    public void expedir(Long pedidoId) {
        List<Object[]> rows = em.createNativeQuery("""
                delete from reserva_endereco where pedido_id = :pedido returning produto_id, endereco_id, quantidade
                """).setParameter("pedido", pedidoId).getResultList();
        for (var row : rows) {
            alterarSaldo(id(row[0]), id(row[1]), -qtd(row[2]));
            gravar(id(row[0]), id(row[1]), null, qtd(row[2]), "Expedição do pedido " + pedidoId);
        }
    }

    void baixarDisponivel(Produto produto, int disponivelAntes, int quantidade, String motivo) {
        var posicoes = saldosInternos(produto.id);
        int livreSemEndereco = disponivelAntes - posicoes.stream().mapToInt(Saldo::livre).sum();
        int restante = Math.max(0, quantidade - livreSemEndereco);
        for (var saldo : posicoes) {
            if (restante == 0) break;
            int baixado = Math.min(restante, saldo.livre());
            if (baixado > 0) {
                alterarSaldo(produto.id, saldo.enderecoId(), -baixado);
                gravar(produto.id, saldo.enderecoId(), null, baixado, motivo);
                restante -= baixado;
            }
        }
        if (restante != 0) throw new ConflictException("O saldo por endereço precisa ser reconciliado.");
    }

    @SuppressWarnings("unchecked")
    public List<Sugestao> sugestoes(Long pedido, Long produto) {
        List<Object[]> rows = em.createNativeQuery("""
                select r.endereco_id, e.codigo, r.quantidade, coalesce(sum(l.quantidade), 0)
                from reserva_endereco r join endereco_estoque e on e.id = r.endereco_id
                left join leitura_saida l on l.pedido_id = r.pedido_id and l.produto_id = r.produto_id
                    and l.endereco_id = r.endereco_id and l.etapa = 'SEPARACAO'
                where r.pedido_id = :pedido and r.produto_id = :produto
                group by r.endereco_id, e.codigo, r.quantidade order by e.codigo
                """).setParameter("pedido", pedido).setParameter("produto", produto).getResultList();
        return rows.stream().map(r -> new Sugestao(id(r[0]), (String) r[1], qtd(r[2]), qtd(r[3]))).toList();
    }

    public void validarLeitura(Long pedido, Long produto, Long endereco, int quantidade, long previstas, long lidas) {
        var sugestoes = sugestoes(pedido, produto);
        if (endereco == null) {
            long restanteEnderecado = sugestoes.stream().mapToLong(s -> s.quantidade() - s.separadas()).sum();
            if (quantidade <= previstas - lidas - restanteEnderecado) return;
            throw new ConflictException("Confirme um endereço reservado para separar estas unidades.");
        }
        boolean permitido = sugestoes.stream().anyMatch(s -> s.enderecoId() == endereco
                && quantidade <= s.quantidade() - s.separadas());
        if (!permitido) throw new ConflictException("O endereço selecionado não tem essa quantidade reservada para o pedido.");
    }

    private Saldo virtual(Produto produto, List<Saldo> posicoes) {
        return new Saldo(null, "Sem endereço", produto.saldoFisico - posicoes.stream().mapToInt(Saldo::quantidade).sum(),
                produto.saldoReservado - posicoes.stream().mapToInt(Saldo::reservado).sum());
    }

    @SuppressWarnings("unchecked")
    private List<Saldo> saldosInternos(Long produto) {
        List<Object[]> rows = em.createNativeQuery("""
                select s.endereco_id, e.codigo, s.quantidade, coalesce(r.quantidade, 0)
                from saldo_endereco s join endereco_estoque e on e.id = s.endereco_id
                left join lateral (
                    select sum(a.quantidade) as quantidade from (
                        select quantidade from reserva_endereco where produto_id = s.produto_id and endereco_id = s.endereco_id
                        union all
                        select r.quantidade from reserva_lote r join saldo_lote sl on sl.id = r.saldo_id
                        join lote_estoque l on l.id = sl.lote_id where l.produto_id = s.produto_id and sl.endereco_id = s.endereco_id
                    ) a
                ) r on true
                where s.produto_id = :produto order by e.codigo
                """).setParameter("produto", produto).getResultList();
        return rows.stream().map(r -> new Saldo(id(r[0]), (String) r[1], qtd(r[2]), qtd(r[3]))).toList();
    }

    void alterarSaldo(Long produto, Long endereco, int quantidade) {
        if (quantidade < 0) {
            em.createNativeQuery("""
                    update saldo_endereco set quantidade = quantidade + :quantidade
                    where produto_id = :produto and endereco_id = :endereco
                    """).setParameter("produto", produto).setParameter("endereco", endereco)
                    .setParameter("quantidade", quantidade).executeUpdate();
        } else {
            em.createNativeQuery("""
                    insert into saldo_endereco (produto_id, endereco_id, quantidade)
                    values (:produto, :endereco, :quantidade)
                    on conflict (armazem_id, produto_id, endereco_id) do update
                    set quantidade = saldo_endereco.quantidade + excluded.quantidade
                    """).setParameter("produto", produto).setParameter("endereco", endereco)
                    .setParameter("quantidade", quantidade).executeUpdate();
        }
    }

    private void gravar(Long produto, Long origem, Long destino, int quantidade, String motivo) {
        em.createNativeQuery("""
                insert into movimento_endereco (produto_id, origem_id, destino_id, quantidade, ocorrido_em, usuario_id, motivo)
                values (:produto, cast(:origem as bigint), cast(:destino as bigint), :quantidade, :agora,
                    cast(:usuario as bigint), :motivo)
                """).setParameter("produto", produto).setParameter("origem", origem).setParameter("destino", destino)
                .setParameter("quantidade", quantidade).setParameter("agora", HorarioOperacional.agora())
                .setParameter("usuario", autenticado.usuarioIdOuNulo()).setParameter("motivo", motivo).executeUpdate();
    }

    private static long id(Object valor) { return ((Number) valor).longValue(); }
    private static int qtd(Object valor) { return ((Number) valor).intValue(); }
}
