package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import mini.system.wms.entity.Recebimento;
import mini.system.wms.entity.enums.StatusRecebimento;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;

@ApplicationScoped
public class ArmazenagemService {
    public record Destino(@Positive long enderecoId) {}
    public record Etiqueta(@NotBlank @Pattern(regexp = "E[0-9]{1,19}") String endereco) {}
    public record Cancelamento(@NotBlank @Size(max = 160) String motivo) {}
    public record Tarefa(long id, long recebimentoId, String nota, long produtoId, String sku, String produto,
            String lote, int quantidade, Long destinoId, String destino, String situacao, String concluidoPor,
            LocalDateTime criadoEm, String motivoCancelamento) {}

    private static final String CONSULTA = """
            select t.id,t.recebimento_id,r.nota_fiscal,t.produto_id,p.codigo,p.nome,t.codigo_lote,t.quantidade,
                   t.destino_id,e.codigo,
                   case when t.cancelado_em is not null then 'CANCELADA'
                        when t.concluido_em is not null then 'CONCLUIDA' else 'PENDENTE' end,
                   t.concluido_por,t.criado_em,t.motivo_cancelamento
            from tarefa_armazenagem t join recebimento r on r.id = t.recebimento_id
            join produto p on p.id = t.produto_id
            left join endereco_estoque e on e.id = t.destino_id
            """;

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final EnderecamentoService enderecos;
    private final LoteEstoqueService lotes;

    public ArmazenagemService(EntityManager em, ArmazemAutenticado autenticado,
            EnderecamentoService enderecos, LoteEstoqueService lotes) {
        this.em = em;
        this.autenticado = autenticado;
        this.enderecos = enderecos;
        this.lotes = lotes;
    }

    public void gerar(Recebimento recebimento) {
        if (!autenticado.ehArmazem()) return;
        em.flush();
        em.createNativeQuery("""
                insert into tarefa_armazenagem (recebimento_id,produto_id,codigo_lote,quantidade)
                select recebimento_id,produto_id,codigo_lote,sum(coalesce(quantidade_recebida,quantidade))
                from recebimento_item where recebimento_id = :recebimento
                group by recebimento_id,produto_id,codigo_lote
                having sum(coalesce(quantidade_recebida,quantidade)) > 0
                """).setParameter("recebimento", recebimento.id).executeUpdate();
    }

    public void estornar(Long recebimentoId) {
        em.createNativeQuery("""
                update tarefa_armazenagem set cancelado_em = localtimestamp, motivo_cancelamento = 'Recebimento reaberto'
                where recebimento_id = :recebimento and cancelado_em is null
                """).setParameter("recebimento", recebimentoId).executeUpdate();
    }

    public List<Tarefa> listar(boolean pendentes, int pagina) {
        String filtro = pendentes ? " where t.concluido_em is null and t.cancelado_em is null" : "";
        String ordem = pendentes ? " order by t.id" : " order by t.id desc";
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(CONSULTA + filtro + ordem, Object[].class)
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList().stream()
                .map(ArmazenagemService::tarefa).toList();
    }

    public Tarefa atribuir(long id, long endereco) {
        supervisor();
        bloquear(id);
        enderecos.exigirEndereco(endereco);
        atualizar(id, "destino_id = :valor", endereco);
        return consultar(id);
    }

    public Tarefa cancelar(long id, String motivo) {
        supervisor();
        bloquear(id);
        atualizar(id, "cancelado_em = localtimestamp, motivo_cancelamento = :valor", motivo.strip());
        return consultar(id);
    }

    public Tarefa concluir(long id, String etiqueta) {
        Tarefa atual = consultar(id);
        var recebimento = em.find(Recebimento.class, atual.recebimentoId(), LockModeType.PESSIMISTIC_WRITE);
        if (recebimento == null || recebimento.status != StatusRecebimento.CONFIRMADO) throw encerrada();
        Tarefa tarefa = bloquear(id);
        if (tarefa.destinoId() == null) throw new ConflictException("O supervisor precisa definir a posição de armazenagem.");
        if (!etiqueta.equals("E" + tarefa.destinoId())) {
            throw new ConflictException("A etiqueta lida é de outro endereço.");
        }
        String motivo = "Armazenagem da tarefa " + id;
        if (tarefa.lote() == null) {
            enderecos.movimentar(new EnderecamentoService.Movimentacao(tarefa.produtoId(), null,
                    tarefa.destinoId(), tarefa.quantidade(), motivo));
        } else {
            long saldo = lotes.saldoSemEndereco(tarefa.produtoId(), tarefa.lote());
            lotes.mover(new LoteEstoqueService.Mover(saldo, tarefa.destinoId(), tarefa.quantidade(), motivo));
        }
        atualizar(id, "concluido_em = localtimestamp, concluido_por = :valor", autenticado.exigirUsuario().login);
        return consultar(id);
    }

    private Tarefa bloquear(long id) {
        var chave = em.createNativeQuery("select id from tarefa_armazenagem where id = :id for update")
                .setParameter("id", id).getSingleResultOrNull();
        if (chave == null) throw new EntityNotFoundException("Tarefa de armazenagem não encontrada.");
        Tarefa tarefa = consultar(id);
        if (!"PENDENTE".equals(tarefa.situacao())) throw encerrada();
        return tarefa;
    }

    private void atualizar(long id, String atribuicao, Object valor) {
        em.createNativeQuery("update tarefa_armazenagem set " + atribuicao + " where id = :id")
                .setParameter("id", id).setParameter("valor", valor).executeUpdate();
    }

    private Tarefa consultar(long id) {
        var row = em.unwrap(org.hibernate.Session.class).createNativeQuery(CONSULTA + " where t.id = :id", Object[].class)
                .setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Tarefa de armazenagem não encontrada.");
        return tarefa(row);
    }

    private void supervisor() {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("A tarefa deve ser gerenciada por um supervisor.");
    }

    private static ConflictException encerrada() {
        return new ConflictException("A tarefa de armazenagem já foi encerrada.");
    }

    private static Tarefa tarefa(Object[] r) {
        return new Tarefa(id(r[0]), id(r[1]), (String) r[2], id(r[3]), (String) r[4], (String) r[5], (String) r[6],
                ((Number) r[7]).intValue(), r[8] == null ? null : id(r[8]), (String) r[9], (String) r[10],
                (String) r[11], r[12] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) r[12],
                (String) r[13]);
    }

    private static long id(Object valor) { return ((Number) valor).longValue(); }
}
