package mini.system.wms.service;

import java.time.LocalDate;
import java.util.List;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class FilaOperacionalService {
    public enum Etapa { SEPARACAO, CONFERENCIA, EXPEDICAO }
    public record Atribuicao(Long usuarioId, @Min(0) @Max(2) int prioridade) {}
    public record Responsavel(Long id, String nome, boolean separador, boolean conferente) {}
    public record Tarefa(Long pedidoId, Long documentoId, String numero, Etapa etapa, LocalDate prazo,
            Long usuarioId, String responsavel, int prioridade, boolean coletor) {}

    private static final String FILA = """
            with fatos as (
                select p.id, p.numero, p.data, p.separado_em, p.checkout_em, (%s) as fluxo
                from pedido p where (%s)
            ), preparacao as (
                select *, (%s) as preparo from fatos
            ), etapas as (
                select p.id, p.numero, p.data, e.id as expedicao, p.fluxo <> 'BALCAO' as coletor,
                    case
                        when p.preparo = 'SEPARACAO' then 'SEPARACAO'
                        when p.preparo = 'CHECKOUT' then 'CONFERENCIA'
                        when e.id is not null then 'EXPEDICAO'
                    end as etapa
                from preparacao p left join expedicao e on e.pedido_id = p.id and e.status = 'PENDENTE'
            )
            """.formatted(SaidaPedidoSql.FLUXO.formatted(
                    "exists (select 1 from volume_checkout v where v.pedido_id = p.id)"),
                    PedidoRepository.SQL_PEDIDO_ABERTO, SaidaPedidoSql.ETAPA_PREPARO);

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final EstrategiaService estrategias;

    public FilaOperacionalService(EntityManager em, ArmazemAutenticado autenticado, EstrategiaService estrategias) {
        this.em = em;
        this.autenticado = autenticado;
        this.estrategias = estrategias;
    }

    @SuppressWarnings("unchecked")
    public List<Tarefa> listar(boolean minhas) {
        var ator = autenticado.exigirUsuario();
        List<Object[]> rows = em.createNativeQuery(FILA + """
                select f.id, case when f.etapa = 'EXPEDICAO' then f.expedicao else f.id end,
                    f.numero, f.etapa, f.data + cast(:prazo as integer), u.id, u.nome, coalesce(t.prioridade, 0), f.coletor
                from etapas f left join tarefa_pedido t on t.pedido_id = f.id and t.etapa = f.etapa
                left join usuario u on u.id = t.usuario_id and u.armazem_id = :unidade
                where f.etapa is not null and (not :minhas or t.usuario_id = :ator)
                order by coalesce(t.prioridade, 0) desc, f.data, f.id
                """).setParameter("prazo", estrategias.getPedido().prazoExpedicaoDashboard)
                .setParameter("unidade", ator.armazem.id).setParameter("minhas", minhas).setParameter("ator", ator.id)
                .setParameter("fluxoPadrao", estrategias.fluxoSaida(null).name()).getResultList();
        return rows.stream().map(r -> new Tarefa(numero(r[0]), numero(r[1]), (String) r[2], Etapa.valueOf((String) r[3]),
                r[4] instanceof java.sql.Date data ? data.toLocalDate() : (LocalDate) r[4], numero(r[5]),
                (String) r[6], ((Number) r[7]).intValue(), (boolean) r[8])).toList();
    }

    public List<Responsavel> responsaveis() {
        var ator = supervisor();
        return em.createQuery("""
                from Usuario u where u.armazem.id = :unidade and u.ativo and u.motivoSuspensao is null order by u.nome
                """, Usuario.class).setParameter("unidade", ator.armazem.id).getResultList().stream()
                .filter(PermissaoTela.EXPEDICOES::permite)
                .map(u -> new Responsavel(u.id, u.nome,
                      u.funcaoSeparador || u.perfil == PerfilUsuario.SUPERVISOR,
                      u.funcaoConferente || u.perfil == PerfilUsuario.SUPERVISOR)).toList();
    }

    public void atribuir(long pedidoId, Etapa etapa, Atribuicao entrada) {
        var ator = supervisor();
        if (em.find(Pedido.class, pedidoId, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new EntityNotFoundException("Pedido não encontrado.");
        }
        if (em.createNativeQuery(FILA + "select id from etapas where id = :pedido and etapa = :etapa")
                .setParameter("pedido", pedidoId).setParameter("etapa", etapa.name())
                .setParameter("fluxoPadrao", estrategias.fluxoSaida(null).name()).getResultList().isEmpty()) {
            throw new ConflictException("O pedido já avançou para outra etapa.");
        }
        if (entrada.usuarioId() != null && responsaveis().stream().noneMatch(u -> u.id().equals(entrada.usuarioId())
                && (etapa != Etapa.SEPARACAO || u.separador())
                && (etapa != Etapa.CONFERENCIA || u.conferente()))) {
            throw new ConflictException("Escolha um usuário ativo com acesso e função adequados à etapa.");
        }
        em.createNativeQuery("""
                insert into tarefa_pedido (armazem_id, pedido_id, etapa, usuario_id, prioridade, atribuido_em)
                values (:unidade, :pedido, :etapa, cast(:usuario as bigint), :prioridade, :agora)
                on conflict (armazem_id, pedido_id, etapa) do update set usuario_id = excluded.usuario_id,
                    prioridade = excluded.prioridade, atribuido_em = excluded.atribuido_em
                """).setParameter("unidade", ator.armazem.id).setParameter("pedido", pedidoId)
                .setParameter("etapa", etapa.name()).setParameter("usuario", entrada.usuarioId())
                .setParameter("prioridade", entrada.prioridade()).setParameter("agora", HorarioOperacional.agora())
                .executeUpdate();
    }

    public void exigirResponsavel(Long pedidoId, Etapa etapa) {
        var usuarios = em.createNativeQuery("""
                select usuario_id from tarefa_pedido where pedido_id = :pedido and etapa = :etapa and usuario_id is not null
                """).setParameter("pedido", pedidoId).setParameter("etapa", etapa.name()).getResultList();
        if (!usuarios.isEmpty() && !numero(usuarios.getFirst()).equals(autenticado.usuarioIdOuNulo())) {
            throw new ConflictException("A tarefa está atribuída a outro operador. Solicite a reatribuição.");
        }
    }

    private Usuario supervisor() {
        var ator = autenticado.exigirUsuario();
        if (ator.perfil != PerfilUsuario.SUPERVISOR) throw new AcessoNegadoException("Atribuição exclusiva do supervisor.");
        return ator;
    }

    private static Long numero(Object n) { return n == null ? null : ((Number) n).longValue(); }
}