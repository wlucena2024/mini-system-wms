package mini.system.wms.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.*;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class CicloInventarioService {
    public record Cadastro(@NotNull @Positive Long produtoId, @Positive Long enderecoId, @Positive Long saldoLoteId,
            @Positive Long responsavelId, @NotNull LocalDate prazo, @Min(1) @Max(365) Integer intervaloDias) {}
    public record Tarefa(Long id, Long produtoId, String sku, String produto, Long enderecoId, String endereco,
            Long saldoLoteId, String lote, Long responsavelId, String responsavel, LocalDate prazo,
            Integer intervaloDias, String situacao, Long contagemId, boolean atrasada) {}
    public record Responsavel(Long id, String nome) {}
    public record Semana(LocalDate inicio, long contagens, long exatas) {}

    private static final String TAREFAS = """
            select c.id,c.produto_id,p.codigo,p.nome,c.endereco_id,e.codigo,c.saldo_lote_id,l.codigo,
                c.responsavel_id,u.nome,c.prazo,c.intervalo_dias,
                case when c.cancelado_em is not null then 'CANCELADA' when i.aprovadoem is not null then 'CONCLUIDA'
                     when i.contagem_cega and i.quantidadecontada <> i.saldoanterior and i.quantidade_recontada is null
                         then 'RECONTAGEM'
                     when i.id is not null then 'EM_APROVACAO' else 'PENDENTE' end, i.id,
                c.cancelado_em is null and i.aprovadoem is null and c.prazo < :hoje
            from ciclo_inventario c join produto p on p.id = c.produto_id
            left join endereco_estoque e on e.id = c.endereco_id
            left join saldo_lote s on s.id = c.saldo_lote_id
            left join lote_estoque l on l.id = s.lote_id
            left join usuario u on u.id = c.responsavel_id and u.armazem_id = c.armazem_id
            left join inventario i on i.armazem_id = c.armazem_id and i.ciclo_id = c.id and i.canceladoem is null
            """;
    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final MovimentacaoEstoqueService estoque;
    private final LoteEstoqueService lotes;
    private final EnderecamentoService enderecos;

    public CicloInventarioService(EntityManager em, ArmazemAutenticado autenticado,
            MovimentacaoEstoqueService estoque, LoteEstoqueService lotes, EnderecamentoService enderecos) {
        this.em = em;
        this.autenticado = autenticado;
        this.estoque = estoque;
        this.lotes = lotes;
        this.enderecos = enderecos;
    }

    public List<Tarefa> listar(int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(TAREFAS + """
                order by (c.cancelado_em is not null or i.aprovadoem is not null),
                    case when c.cancelado_em is null and i.aprovadoem is null then c.prazo end,
                    c.id desc
                """, Object[].class).setParameter("hoje", HorarioOperacional.hoje()).setFirstResult(pagina * 50).setMaxResults(50)
                .getResultList().stream().map(CicloInventarioService::tarefa).toList();
    }

    public Tarefa consultar(long id) {
        var row = em.unwrap(org.hibernate.Session.class).createNativeQuery(TAREFAS + " where c.id = :id", Object[].class)
                .setParameter("hoje", HorarioOperacional.hoje()).setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Tarefa de inventário não encontrada.");
        return tarefa(row);
    }

    public List<Tarefa> tarefasDoColetor(int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        var usuario = autenticado.exigirUsuario();
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(TAREFAS + """
                where c.cancelado_em is null and (
                    (i.id is null and (c.responsavel_id is null or c.responsavel_id = :usuario or :supervisor))
                    or (i.aprovadoem is null and i.contagem_cega and i.quantidadecontada <> i.saldoanterior
                        and i.quantidade_recontada is null and i.contado_por_id <> :usuario)
                ) order by c.prazo, c.id
                """, Object[].class).setParameter("hoje", HorarioOperacional.hoje())
                .setParameter("usuario", usuario.id).setParameter("supervisor", autenticado.ehSupervisor())
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList().stream()
                .map(CicloInventarioService::tarefa).toList();
    }

    public Tarefa criar(Cadastro dados) {
        supervisor();
        var produto = estoque.lockProdutos(List.of(dados.produtoId())).getFirst();
        if (!produto.ativo) throw new ConflictException("O produto está inativo.");
        var lote = lotes.exigirSaldo(produto.id, dados.saldoLoteId(), produto.controlaLote);
        Long endereco = dados.enderecoId();
        if (lote != null) {
            if (endereco != null && !endereco.equals(lote.enderecoId())) {
                throw new ConflictException("A posição selecionada não corresponde ao lote.");
            }
            endereco = lote.enderecoId();
        } else if (endereco != null) {
            enderecos.saldoNoEndereco(produto.id, endereco);
        }
        if (dados.responsavelId() != null) validarResponsavel(dados.responsavelId());
        var id = numero(em.createNativeQuery("""
                insert into ciclo_inventario (produto_id,endereco_id,saldo_lote_id,responsavel_id,prazo,intervalo_dias)
                values (:produto,cast(:endereco as bigint),cast(:lote as bigint),cast(:responsavel as bigint),
                    :prazo,cast(:intervalo as int)) returning id
                """).setParameter("produto", produto.id).setParameter("endereco", endereco)
                .setParameter("lote", dados.saldoLoteId()).setParameter("responsavel", dados.responsavelId())
                .setParameter("prazo", dados.prazo()).setParameter("intervalo", dados.intervaloDias()).getSingleResult());
        return consultar(id);
    }

    public List<Responsavel> responsaveis() {
        supervisor();
        return em.createQuery("""
                from Usuario where armazem.id = :unidade and ativo and motivoSuspensao is null order by nome,id
                """, Usuario.class).setParameter("unidade", autenticado.exigirUsuario().armazem.id)
                .getResultList().stream().filter(PermissaoTela.ESTOQUE::permite).map(u -> new Responsavel(u.id, u.nome)).toList();
    }

    public Tarefa atribuir(long id, Long responsavelId) {
        supervisor();
        bloquear(id);
        var tarefa = consultar(id);
        if (!"PENDENTE".equals(tarefa.situacao())) throw new ConflictException("Atribua somente tarefas pendentes.");
        if (responsavelId != null) validarResponsavel(responsavelId);
        em.createNativeQuery("update ciclo_inventario set responsavel_id = cast(:usuario as bigint) where id = :id")
                .setParameter("usuario", responsavelId).setParameter("id", id).executeUpdate();
        return consultar(id);
    }

    public Tarefa cancelar(long id) {
        supervisor();
        bloquear(id);
        var tarefa = consultar(id);
        if ("CANCELADA".equals(tarefa.situacao())) return tarefa;
        if (!"PENDENTE".equals(tarefa.situacao())) throw new ConflictException("Cancele somente tarefas pendentes.");
        em.createNativeQuery("update ciclo_inventario set cancelado_em = :agora where id = :id")
                .setParameter("agora", HorarioOperacional.agora()).setParameter("id", id).executeUpdate();
        return consultar(id);
    }

    public void validarContagem(long id, Long produto, Long endereco, Long saldoLote) {
        bloquear(id);
        var tarefa = consultar(id);
        if (!"PENDENTE".equals(tarefa.situacao())) throw new ConflictException("A tarefa já tem contagem ou foi cancelada.");
        if (!Objects.equals(produto, tarefa.produtoId()) || !Objects.equals(endereco, tarefa.enderecoId())
                || !Objects.equals(saldoLote, tarefa.saldoLoteId())) {
            throw new ConflictException("Produto, posição ou lote diferentes da tarefa.");
        }
        if (tarefa.responsavelId() != null && !autenticado.ehSupervisor()
                && !tarefa.responsavelId().equals(autenticado.exigirUsuario().id)) {
            throw new AcessoNegadoException("A tarefa está atribuída a outro operador.");
        }
    }

    public void agendarProxima(long id) {
        em.createNativeQuery("""
                insert into ciclo_inventario (armazem_id,produto_id,endereco_id,saldo_lote_id,responsavel_id,
                    prazo,intervalo_dias,anterior_id)
                select c.armazem_id,c.produto_id,c.endereco_id,c.saldo_lote_id,c.responsavel_id,
                    greatest(c.prazo,cast(:hoje as date)) + c.intervalo_dias,c.intervalo_dias,c.id
                from ciclo_inventario c where c.id = :id and c.intervalo_dias is not null
                on conflict (armazem_id,anterior_id) do nothing
                """).setParameter("hoje", HorarioOperacional.hoje()).setParameter("id", id).executeUpdate();
    }

    public List<Semana> acuracidade() {
        var inicio = HorarioOperacional.hoje().with(java.time.DayOfWeek.MONDAY).minusWeeks(7);
        return em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                with semanas as (
                    select generate_series(cast(:inicio as date), cast(:inicio as date) + 49, interval '7 days')::date as dia
                ), totais as (
                    select cast(date_trunc('week',aprovadoem) as date) as dia,count(*) as contagens,
                        count(*) filter (where saldoanterior = coalesce(quantidade_recontada, quantidadecontada)) as exatas
                    from inventario where ciclo_id is not null and aprovadoem >= :inicio group by 1
                )
                select s.dia,coalesce(t.contagens,0),coalesce(t.exatas,0)
                from semanas s left join totais t using (dia) order by s.dia
                """, Object[].class).setParameter("inicio", inicio).getResultList().stream()
                .map(r -> new Semana(data(r[0]), numero(r[1]), numero(r[2]))).toList();
    }

    private void validarResponsavel(long id) {
        var unidade = autenticado.exigirUsuario().armazem.id;
        var usuario = em.createQuery("from Usuario where id = :id and armazem.id = :unidade and ativo and motivoSuspensao is null",
                Usuario.class).setParameter("id", id).setParameter("unidade", unidade).getSingleResultOrNull();
        if (usuario == null || !PermissaoTela.ESTOQUE.permite(usuario)) {
            throw new ConflictException("Selecione um usuário ativo desta unidade com acesso ao estoque.");
        }
    }

    private void bloquear(long id) {
        if (em.createNativeQuery("select id from ciclo_inventario where id = :id for update")
                .setParameter("id", id).getSingleResultOrNull() == null) throw new EntityNotFoundException("Tarefa não encontrada.");
    }

    private void supervisor() {
        if (autenticado.exigirUsuario().perfil != PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("A programação do inventário exige um supervisor.");
        }
    }

    private static Tarefa tarefa(Object[] r) {
        return new Tarefa(numero(r[0]),numero(r[1]),(String)r[2],(String)r[3],numero(r[4]),(String)r[5],
                numero(r[6]),(String)r[7],numero(r[8]),(String)r[9],data(r[10]),(Integer)r[11],(String)r[12],
                numero(r[13]),(boolean)r[14]);
    }
    private static Long numero(Object valor) { return valor == null ? null : ((Number) valor).longValue(); }
    private static LocalDate data(Object valor) { return valor instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) valor; }
}
