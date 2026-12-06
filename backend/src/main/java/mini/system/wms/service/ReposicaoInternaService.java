package mini.system.wms.service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import mini.system.wms.entity.Produto;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;

@ApplicationScoped
public class ReposicaoInternaService {
    public record Cadastro(@Positive long produtoId, @Positive long destinoId, @Positive int minimo) {}
    public record Execucao(@Positive long origemId, @Positive Long saldoLoteId, @Positive int quantidade,
            @NotBlank @Pattern(regexp = "E[0-9]{1,19}") String etiquetaOrigem,
            @NotBlank @Pattern(regexp = "E[0-9]{1,19}") String etiquetaDestino,
            @Pattern(regexp = "L[0-9]{1,19}") String etiquetaLote) {}
    public record Sugestao(long origemId, String origem, Long saldoLoteId, String lote, int quantidade) {}
    public record Regra(long id, long produtoId, String sku, String produto, long destinoId, String destino,
            int minimo, int disponivel, Sugestao sugestao) {}
    private record Configuracao(long id, long produtoId, String sku, String produto, long destinoId, String destino,
            int minimo, boolean controlaLote, boolean ativo) {}

    private static final String REGRAS = """
            select r.id,r.produto_id,p.codigo,p.nome,r.destino_id,e.codigo,r.minimo,p.controla_lote,p.ativo
            from regra_reposicao_interna r join produto p on p.id = r.produto_id
            join endereco_estoque e on e.id = r.destino_id
            """;
    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final MovimentacaoEstoqueService estoque;
    private final EnderecamentoService enderecos;
    private final LoteEstoqueService lotes;

    public ReposicaoInternaService(EntityManager em, ArmazemAutenticado autenticado, MovimentacaoEstoqueService estoque,
            EnderecamentoService enderecos, LoteEstoqueService lotes) {
        this.em = em;
        this.autenticado = autenticado;
        this.estoque = estoque;
        this.enderecos = enderecos;
        this.lotes = lotes;
    }

    public List<Regra> listar(int pagina) {
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(REGRAS + " order by p.codigo,e.codigo,r.id", Object[].class)
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList().stream()
                .map(ReposicaoInternaService::configuracao).map(this::calcular).toList();
    }

    public Regra salvar(Cadastro dados) {
        supervisor();
        Produto produto = estoque.lockProdutos(List.of(dados.produtoId())).getFirst();
        if (!produto.ativo) throw new ConflictException("Selecione um produto ativo.");
        enderecos.exigirEndereco(dados.destinoId());
        var id = em.createNativeQuery("""
                insert into regra_reposicao_interna (produto_id,destino_id,minimo) values (:produto,:destino,:minimo)
                on conflict (armazem_id,produto_id,destino_id) do update set minimo = excluded.minimo returning id
                """).setParameter("produto", produto.id).setParameter("destino", dados.destinoId())
                .setParameter("minimo", dados.minimo()).getSingleResult();
        return calcular(buscar(id(id)));
    }

    public void excluir(long id) {
        supervisor();
        var regra = buscar(id);
        estoque.lockProdutos(List.of(regra.produtoId()));
        em.createNativeQuery("delete from regra_reposicao_interna where id = :id").setParameter("id", id).executeUpdate();
    }

    public Regra repor(long id, Execucao dados) {
        estoque.lockProdutos(List.of(buscar(id).produtoId()));
        var regra = calcular(buscar(id));
        var origem = regra.sugestao();
        if (origem == null || origem.origemId() != dados.origemId()
                || !Objects.equals(origem.saldoLoteId(), dados.saldoLoteId()) || dados.quantidade() > origem.quantidade()) {
            throw new ConflictException("O saldo ou a sugestão mudou. Atualize a reposição antes de continuar.");
        }
        if (!dados.etiquetaOrigem().equals("E" + origem.origemId())
                || !dados.etiquetaDestino().equals("E" + regra.destinoId())
                || (origem.saldoLoteId() != null && !("L" + origem.saldoLoteId()).equals(dados.etiquetaLote()))) {
            throw new ConflictException("Confira as etiquetas de origem, destino e lote da sugestão.");
        }
        String motivo = "Reposição interna da posição " + regra.destinoId();
        if (origem.saldoLoteId() == null) {
            enderecos.movimentar(new EnderecamentoService.Movimentacao(regra.produtoId(), origem.origemId(),
                    regra.destinoId(), dados.quantidade(), motivo));
        } else {
            lotes.mover(new LoteEstoqueService.Mover(origem.saldoLoteId(), regra.destinoId(), dados.quantidade(), motivo));
        }
        return calcular(buscar(id));
    }

    private Regra calcular(Configuracao regra) {
        var picking = new HashSet<Long>();
        for (var id : em.createNativeQuery("select destino_id from regra_reposicao_interna where produto_id = :produto")
                .setParameter("produto", regra.produtoId()).getResultList()) picking.add(id(id));
        int disponivel;
        Sugestao sugestao;
        if (regra.controlaLote()) {
            var saldos = lotes.saldosValidosEnderecados(regra.produtoId());
            disponivel = saldos.stream().filter(lote -> lote.enderecoId() == regra.destinoId())
                    .mapToInt(lote -> lote.quantidade() - lote.reservado()).sum();
            var origem = saldos.stream().filter(lote -> !picking.contains(lote.enderecoId())).findFirst().orElse(null);
            sugestao = origem == null ? null : new Sugestao(origem.enderecoId(), origem.endereco(), origem.saldoId(),
                    origem.lote(), Math.min(regra.minimo() - disponivel, origem.quantidade() - origem.reservado()));
        } else {
            var saldos = enderecos.saldos(regra.produtoId(), jakarta.persistence.LockModeType.NONE);
            disponivel = saldos.stream().filter(saldo -> Objects.equals(saldo.enderecoId(), regra.destinoId()))
                    .mapToInt(EnderecamentoService.Saldo::livre).findFirst().orElse(0);
            var origem = saldos.stream().filter(saldo -> saldo.enderecoId() != null && saldo.livre() > 0
                    && !picking.contains(saldo.enderecoId())).findFirst().orElse(null);
            sugestao = origem == null ? null : new Sugestao(origem.enderecoId(), origem.codigo(), null, null,
                    Math.min(regra.minimo() - disponivel, origem.livre()));
        }
        return new Regra(regra.id(), regra.produtoId(), regra.sku(), regra.produto(), regra.destinoId(), regra.destino(),
                regra.minimo(), disponivel, regra.ativo() && sugestao != null && sugestao.quantidade() > 0 ? sugestao : null);
    }

    private Configuracao buscar(long id) {
        var row = em.unwrap(org.hibernate.Session.class).createNativeQuery(REGRAS + " where r.id = :id", Object[].class)
                .setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Regra de reposição não encontrada.");
        return configuracao(row);
    }

    private void supervisor() {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("A configuração exige um supervisor.");
    }

    private static Configuracao configuracao(Object[] row) {
        return new Configuracao(id(row[0]), id(row[1]), (String) row[2], (String) row[3], id(row[4]), (String) row[5],
                ((Number) row[6]).intValue(), (boolean) row[7], (boolean) row[8]);
    }
    private static long id(Object valor) { return ((Number) valor).longValue(); }
}
