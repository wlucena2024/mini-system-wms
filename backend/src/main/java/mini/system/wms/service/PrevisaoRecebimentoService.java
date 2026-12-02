package mini.system.wms.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class PrevisaoRecebimentoService {
    public enum Decisao { CANCELADA, ENCERRADA }
    public enum Situacao { ABERTA, PARCIAL, RECEBIDA, COM_DIVERGENCIA, CANCELADA, ENCERRADA }

    public record Item(@NotNull @Positive Long produtoId, @Positive int quantidade) {}
    public record Cadastro(@NotNull @Positive Long fornecedorId, @NotBlank @Size(max = 100) String referencia,
            @NotNull LocalDate previstaPara, @NotEmpty @Size(max = 200) List<@Valid @NotNull Item> itens) {}
    public record Encerramento(@NotNull Decisao decisao, @NotBlank @Size(max = 160) String motivo) {}
    public record Resumo(long id, long fornecedorId, String fornecedor, String referencia, LocalDate previstaPara,
            Situacao situacao, boolean atrasada, long prevista, long recebida, long pendente, long excedente,
            String motivo, String decididoPor, LocalDateTime decididoEm) {}
    public record Saldo(long produtoId, String codigo, String nome, long prevista, long recebida, long pendente, long excedente) {}
    public record Nota(long id, String notaFiscal, String status, LocalDate data) {}
    public record Detalhe(Resumo previsao, List<Saldo> itens, List<Nota> notas) {}
    public record Vinculo(long fornecedorId, String fornecedor) {}

    private static final String RESUMOS = """
            select p.id, p.fornecedor_id, p.fornecedor, p.referencia,p.prevista_para,
                case when p.decisao is not null then p.decisao when t.excedente > 0 then 'COM_DIVERGENCIA'
                    when t.pendente = 0 then 'RECEBIDA' when t.recebida > 0 then 'PARCIAL' else 'ABERTA' end,
                p.decisao is null and t.pendente > 0 and p.prevista_para < :hoje,
                t.prevista,t.recebida,t.pendente,t.excedente,p.motivo,p.decidido_por,p.decidido_em
            from previsao_recebimento p join previsao_recebimento_totais t
                on t.armazem_id = p.armazem_id and t.previsao_id = p.id
            """;
    private final EntityManager em;
    private final DadosMestresService entidades;
    private final ArmazemAutenticado autenticado;

    public PrevisaoRecebimentoService(EntityManager em, DadosMestresService entidades, ArmazemAutenticado autenticado) {
        this.em = em;
        this.entidades = entidades;
        this.autenticado = autenticado;
    }

    @SuppressWarnings("unchecked")
    public List<Resumo> listar(String busca, int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        List<Object[]> dados = em.createNativeQuery(RESUMOS + """
                where position(lower(:busca) in lower(p.referencia)) > 0 or position(lower(:busca) in lower(p.fornecedor)) > 0
                order by p.decisao nulls first, p.prevista_para desc, p.id desc
                """).setParameter("busca", busca == null ? "" : busca.strip()).setParameter("hoje", HorarioOperacional.hoje())
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return dados.stream().map(PrevisaoRecebimentoService::resumo).toList();
    }

    @SuppressWarnings("unchecked")
    public Detalhe consultar(long id) {
        var previsao = resumo(id);
        List<Object[]> itens = em.createNativeQuery("""
                select s.produto_id,p.codigo,p.nome,s.prevista,s.recebida
                from previsao_recebimento_saldo s join produto p on p.armazem_id = s.armazem_id and p.id = s.produto_id
                where s.previsao_id = :id order by p.codigo,p.id
                """).setParameter("id", id).getResultList();
        List<Object[]> notas = em.createNativeQuery("""
                select id,nota_fiscal,status,data from recebimento where previsao_id = :id order by id desc
                """).setParameter("id", id).getResultList();
        return new Detalhe(previsao, itens.stream().map(r -> {
            long prevista = numero(r[3]), recebida = numero(r[4]);
            return new Saldo(numero(r[0]), (String) r[1], (String) r[2], prevista, recebida,
                    Math.max(0, prevista - recebida), Math.max(0, recebida - prevista));
        }).toList(), notas.stream().map(r -> new Nota(numero(r[0]), (String) r[1], (String) r[2], data(r[3]))).toList());
    }

    public Detalhe criar(Cadastro dados) {
        var ids = dados.itens().stream().map(Item::produtoId).distinct().toList();
        if (ids.size() != dados.itens().size()) throw new BusinessException("Informe cada produto uma vez por previsão.");
        var ativos = numero(em.createNativeQuery("select count(*) from produto where id in (:ids) and ativo")
                .setParameter("ids", ids).getSingleResult());
        if (ativos != ids.size()) throw new EntityNotFoundException("Um dos produtos está inativo ou não pertence à unidade.");
        String fornecedor = entidades.nomeAtivo(dados.fornecedorId(), DadosMestresService.Papel.FORNECEDOR);
        long id = numero(em.createNativeQuery("""
                insert into previsao_recebimento (fornecedor_id, fornecedor, referencia, prevista_para, criado_em)
                values (:fornecedor,:nome,:referencia,:data,:agora) returning id
                """).setParameter("fornecedor", dados.fornecedorId()).setParameter("nome", fornecedor)
                .setParameter("referencia", dados.referencia().strip()).setParameter("data", dados.previstaPara())
                .setParameter("agora", HorarioOperacional.agora()).getSingleResult());
        String[] produtos = dados.itens().stream().map(i -> i.produtoId().toString()).toArray(String[]::new);
        String[] quantidades = dados.itens().stream().map(i -> Integer.toString(i.quantidade())).toArray(String[]::new);
        em.createNativeQuery("""
                insert into previsao_recebimento_item (previsao_id, produto_id, quantidade)
                select :id, produto, quantidade from
                    unnest(cast(:produtos as bigint[]), cast(:quantidades as int[])) itens(produto,quantidade)
                """).setParameter("id", id).setParameter("produtos", "{" + String.join(",", produtos) + "}")
                .setParameter("quantidades", "{" + String.join(",", quantidades) + "}").executeUpdate();
        return consultar(id);
    }

    public Vinculo exigirAberta(Long id) {
        if (id == null) return null;
        var dados = bloquear(id);
        exigirSemDecisao(dados[2]);
        return new Vinculo(numero(dados[0]), (String) dados[1]);
    }

    public Detalhe decidir(long id, Encerramento dados) {
        var usuario = autenticado.exigirUsuario();
        if (!autenticado.ehSupervisor()) throw new mini.system.wms.exception.AcessoNegadoException("A decisão exige um supervisor.");
        var dadosBloqueados = bloquear(id);
        if (dados.decisao().name().equals(dadosBloqueados[2])) return consultar(id);
        exigirSemDecisao(dadosBloqueados[2]);
        var atual = resumo(id);
        if (dados.decisao() == Decisao.CANCELADA && atual.recebida() != 0) {
            throw new ConflictException("Uma previsão com mercadoria recebida deve ser encerrada.");
        }
        if (dados.decisao() == Decisao.ENCERRADA && (atual.recebida() == 0 || atual.situacao() == Situacao.RECEBIDA)) {
            throw new ConflictException("Encerre com diferença somente previsões parcialmente recebidas ou com excedentes.");
        }
        em.createNativeQuery("""
                update previsao_recebimento set decisao = :decisao, motivo = :motivo, decidido_em = :agora,
                    decidido_por = :usuario where id = :id
                """).setParameter("id", id).setParameter("decisao", dados.decisao().name())
                .setParameter("motivo", dados.motivo().strip()).setParameter("agora", HorarioOperacional.agora())
                .setParameter("usuario", usuario.login).executeUpdate();
        return consultar(id);
    }

    private Object[] bloquear(long id) {
        var dados = (Object[]) em.createNativeQuery("""
                select fornecedor_id,fornecedor,decisao from previsao_recebimento where id = :id for update
                """).setParameter("id", id).getSingleResultOrNull();
        if (dados == null) throw new EntityNotFoundException("Previsão de recebimento não encontrada.");
        return dados;
    }

    private static void exigirSemDecisao(Object decisao) {
        if (decisao != null) throw new ConflictException("A previsão está " + ((String) decisao).toLowerCase(Locale.ROOT) + ".");
    }

    private Resumo resumo(long id) {
        var dados = (Object[]) em.createNativeQuery(RESUMOS + " where p.id = :id")
                .setParameter("id", id).setParameter("hoje", HorarioOperacional.hoje()).getSingleResultOrNull();
        if (dados == null) throw new EntityNotFoundException("Previsão de recebimento não encontrada.");
        return resumo(dados);
    }

    private static Resumo resumo(Object[] r) {
        return new Resumo(numero(r[0]), numero(r[1]), (String) r[2], (String) r[3], data(r[4]),
                Situacao.valueOf((String) r[5]), (boolean) r[6], numero(r[7]), numero(r[8]), numero(r[9]), numero(r[10]),
                (String) r[11], (String) r[12], r[13] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) r[13]);
    }

    private static LocalDate data(Object valor) {
        return valor instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) valor;
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }
}
