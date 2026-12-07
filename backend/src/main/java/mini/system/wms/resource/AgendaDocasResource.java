package mini.system.wms.resource;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.hibernate.Session;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/agenda-docas")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AgendaDocasResource {
    public enum Tipo { RECEBIMENTO, CARGA }
    public enum Estado { AGENDADO, CHEGOU, EM_OPERACAO, SAIU, CANCELADO }
    public record Doca(long id, String nome) {}
    public record CadastroDoca(@NotBlank @Size(max = 60) String nome) {}
    public record Referencia(long id, String nome) {}
    public record Cadastro(@NotNull @Positive Long docaId, @NotNull Tipo tipo, @NotNull @Positive Long referenciaId,
            @NotNull LocalDateTime inicio, @NotNull LocalDateTime fim, @Size(max = 12) String placa) {}
    public record Evento(@NotNull Estado estado, @Size(max = 12) String placa) {}
    public record Horario(long id, long docaId, String doca, Tipo tipo, long referenciaId, String referencia,
            String placa, LocalDateTime inicio, LocalDateTime fim, Estado estado, LocalDateTime chegada,
            LocalDateTime operacao, LocalDateTime saida, Long esperaMinutos) {}
    public record Agenda(LocalDate dia, List<Doca> docas, List<Horario> horarios, boolean podeCadastrarDoca) {}

    private static final String CONSULTA = """
            select a.id, d.id, d.nome, a.previsao_id, a.carga_id,
                coalesce(p.referencia || ' · ' || p.fornecedor, 'Carga #' || c.id || ' · ' || c.transportadora),
                a.placa, a.inicio, a.fim, a.estado, a.chegada_em, a.operacao_em, a.saida_em
            from agenda_doca a join doca_operacional d on d.armazem_id = a.armazem_id and d.id = a.doca_id
            left join previsao_recebimento p on p.armazem_id = a.armazem_id and p.id = a.previsao_id
            left join carga_transporte c on c.armazem_id = a.armazem_id and c.id = a.carga_id
            """;
    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final OperacaoIdempotente idempotencia;

    public AgendaDocasResource(EntityManager em, ArmazemAutenticado autenticado, OperacaoIdempotente idempotencia) {
        this.em = em;
        this.autenticado = autenticado;
        this.idempotencia = idempotencia;
    }

    @GET
    public Agenda agenda(@QueryParam("dia") LocalDate dia) {
        LocalDate data = dia == null ? HorarioOperacional.hoje() : dia;
        var docas = em.unwrap(Session.class).createNativeQuery("""
                select id, nome from doca_operacional where armazem_id = :unidade order by nome, id
                """, Object[].class).setParameter("unidade", unidade()).getResultList().stream()
                .map(r -> new Doca(numero(r[0]), (String) r[1])).toList();
        var horarios = em.unwrap(Session.class).createNativeQuery(CONSULTA + """
                where a.armazem_id = :unidade
                    and ((a.inicio < :fim and a.fim > :inicio) or (:hoje and a.estado in ('CHEGOU','EM_OPERACAO')))
                order by a.inicio, a.doca_id, a.id
                """, Object[].class).setParameter("unidade", unidade()).setParameter("inicio", data.atStartOfDay())
                .setParameter("fim", data.plusDays(1).atStartOfDay()).setParameter("hoje", data.equals(HorarioOperacional.hoje()))
                .getResultList().stream().map(AgendaDocasResource::horario).toList();
        return new Agenda(data, docas, horarios, autenticado.ehSupervisor());
    }

    @GET @Path("/referencias")
    public List<Referencia> referencias(@QueryParam("tipo") @NotNull Tipo tipo, @QueryParam("busca") @DefaultValue("") @Size(max = 120) String busca) {
        String sql = tipo == Tipo.CARGA ? """
                select id, 'Carga #' || id || ' · ' || transportadora from carga_transporte
                where armazem_id = :unidade and estado = 'PREPARADA'
                    and position(lower(:busca) in lower(id || ' ' || transportadora)) > 0
                order by id desc
                """ : """
                select id, referencia || ' · ' || fornecedor from previsao_recebimento
                where armazem_id = :unidade and decisao is null
                    and position(lower(:busca) in lower(referencia || ' ' || fornecedor)) > 0
                order by prevista_para, id
                """;
        return em.unwrap(Session.class).createNativeQuery(sql, Object[].class).setParameter("unidade", unidade())
                .setParameter("busca", busca.strip()).setMaxResults(50).getResultList().stream()
                .map(r -> new Referencia(numero(r[0]), (String) r[1])).toList();
    }

    @POST @Path("/docas")
    public Doca criarDoca(@Valid @NotNull CadastroDoca dados) {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("Somente o supervisor titular cadastra docas.");
        String nome = dados.nome().strip();
        Object resultado = em.createNativeQuery("""
                insert into doca_operacional (armazem_id, nome) values (:unidade, :nome)
                on conflict do nothing returning id
                """).setParameter("unidade", unidade()).setParameter("nome", nome).getSingleResultOrNull();
        if (resultado == null) throw new ConflictException("Já existe uma doca com esse nome.");
        return new Doca(numero(resultado), nome);
    }

    @POST
    public Object agendar(@Valid @NotNull Cadastro dados, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("agenda-doca", dados), () -> gravar(0, dados));
    }

    @PUT @Path("/{id}")
    public long reagendar(@PathParam("id") long id, @Valid @NotNull Cadastro dados) {
        if (!Estado.AGENDADO.name().equals(bloquear(id)[0])) throw new ConflictException("Reagende antes da chegada do veículo.");
        return gravar(id, dados);
    }

    @PUT @Path("/{id}/estado")
    public void mudar(@PathParam("id") long id, @Valid @NotNull Evento dados) {
        var registro = bloquear(id);
        var atual = Estado.valueOf((String) registro[0]);
        var proximo = dados.estado();
        if (atual == proximo) return;
        String coluna = switch (proximo) {
            case CHEGOU -> atual == Estado.AGENDADO ? "chegada_em" : null;
            case EM_OPERACAO -> atual == Estado.CHEGOU ? "operacao_em" : null;
            case SAIU -> atual == Estado.EM_OPERACAO ? "saida_em" : null;
            case CANCELADO -> atual == Estado.AGENDADO || atual == Estado.CHEGOU ? "" : null;
            case AGENDADO -> null;
        };
        if (coluna == null) throw new ConflictException("A sequência de portaria avançou. Atualize a agenda.");
        if (proximo == Estado.EM_OPERACAO) {
            bloquearDoca(numero(registro[1]));
            if (em.createNativeQuery("""
                    select 1 from agenda_doca where armazem_id = :unidade and doca_id = :doca and estado = 'EM_OPERACAO'
                    """).setParameter("unidade", unidade()).setParameter("doca", numero(registro[1])).setMaxResults(1)
                    .getSingleResultOrNull() != null) throw new ConflictException("Já há um veículo em operação nessa doca.");
        }
        String ajustes = coluna.isEmpty() ? "" : ", " + coluna + " = :agora";
        if (proximo == Estado.CHEGOU && dados.placa() != null && !dados.placa().isBlank()) ajustes += ", placa = :placa";
        var sql = em.createNativeQuery("update agenda_doca set estado = :estado, alterado_por = :ator" + ajustes
                + " where armazem_id = :unidade and id = :id").setParameter("estado", proximo.name())
                .setParameter("ator", autenticado.exigirUsuario().login).setParameter("unidade", unidade()).setParameter("id", id);
        if (!coluna.isEmpty()) sql.setParameter("agora", HorarioOperacional.agora());
        if (ajustes.contains(":placa")) sql.setParameter("placa", placa(dados.placa()));
        sql.executeUpdate();
    }

    private long gravar(long id, Cadastro dados) {
        if (!dados.fim().isAfter(dados.inicio()) || Duration.between(dados.inicio(), dados.fim()).compareTo(Duration.ofHours(24)) > 0) {
            throw new BusinessException("Escolha um horário final após o início e uma janela de até 24 horas.");
        }
        bloquearDoca(dados.docaId());
        String origem = dados.tipo() == Tipo.CARGA ? "carga_transporte" : "previsao_recebimento";
        String ativo = dados.tipo() == Tipo.CARGA ? "estado = 'PREPARADA'" : "decisao is null";
        if (em.createNativeQuery("select id from " + origem + " where armazem_id = :unidade and id = :ref and " + ativo)
                .setParameter("unidade", unidade()).setParameter("ref", dados.referenciaId()).getSingleResultOrNull() == null) {
            throw new EntityNotFoundException("Documento disponível para agendamento não encontrado.");
        }
        var conflito = em.createNativeQuery("""
                select 1 from agenda_doca where armazem_id = :unidade and id <> :id and doca_id = :doca
                    and estado in ('AGENDADO','CHEGOU','EM_OPERACAO') and inicio < :fim and fim > :inicio
                """).setParameter("unidade", unidade()).setParameter("id", id).setParameter("doca", dados.docaId())
                .setParameter("fim", dados.fim()).setParameter("inicio", dados.inicio()).setMaxResults(1).getSingleResultOrNull();
        if (conflito != null) throw new ConflictException("A doca já está reservada nesse horário.");

        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:chave, 0))")
                .setParameter("chave", "pontewms:agenda:" + unidade() + ":" + dados.tipo() + ":" + dados.referenciaId())
                .getSingleResult();
        String coluna = dados.tipo() == Tipo.CARGA ? "carga_id" : "previsao_id";
        if (em.createNativeQuery("select id from agenda_doca where armazem_id = :unidade and id <> :id and " + coluna
                + " = :ref and estado in ('AGENDADO','CHEGOU','EM_OPERACAO')").setParameter("unidade", unidade())
                .setParameter("id", id).setParameter("ref", dados.referenciaId()).setMaxResults(1).getSingleResultOrNull() != null) {
            throw new ConflictException("O documento já tem um agendamento aberto.");
        }
        String sql = id == 0 ? """
                insert into agenda_doca (armazem_id, doca_id, previsao_id, carga_id, placa, inicio, fim, alterado_por)
                values (:unidade, :doca, cast(:previsao as bigint), cast(:carga as bigint), cast(:placa as varchar), :inicio, :fim, :ator)
                returning id
                """ : """
                update agenda_doca set doca_id = :doca, previsao_id = cast(:previsao as bigint), carga_id = cast(:carga as bigint),
                    placa = cast(:placa as varchar), inicio = :inicio, fim = :fim, alterado_por = :ator
                where armazem_id = :unidade and id = :id returning id
                """;
        var gravacao = em.createNativeQuery(sql).setParameter("unidade", unidade()).setParameter("doca", dados.docaId())
                .setParameter("previsao", dados.tipo() == Tipo.RECEBIMENTO ? dados.referenciaId() : null)
                .setParameter("carga", dados.tipo() == Tipo.CARGA ? dados.referenciaId() : null)
                .setParameter("placa", placa(dados.placa())).setParameter("inicio", dados.inicio()).setParameter("fim", dados.fim())
                .setParameter("ator", autenticado.exigirUsuario().login);
        if (id > 0) gravacao.setParameter("id", id);
        return numero(gravacao.getSingleResult());
    }

    private void bloquearDoca(long id) {
        if (em.createNativeQuery("select id from doca_operacional where armazem_id = :unidade and id = :id for update")
                .setParameter("unidade", unidade()).setParameter("id", id).getSingleResultOrNull() == null) {
            throw new EntityNotFoundException("Doca não encontrada.");
        }
    }

    private Object[] bloquear(long id) {
        var registro = (Object[]) em.createNativeQuery("""
                select estado, doca_id from agenda_doca where armazem_id = :unidade and id = :id for update
                """).setParameter("unidade", unidade()).setParameter("id", id).getSingleResultOrNull();
        if (registro == null) throw new EntityNotFoundException("Agendamento não encontrado.");
        return registro;
    }

    private long unidade() { return autenticado.exigirUsuario().armazem.id; }
    private static long numero(Object valor) { return ((Number) valor).longValue(); }
    private static String placa(String valor) { return valor == null || valor.isBlank() ? null : valor.strip().toUpperCase(Locale.ROOT); }
    private static LocalDateTime hora(Object valor) {
        return valor instanceof java.sql.Timestamp timestamp ? timestamp.toLocalDateTime() : (LocalDateTime) valor;
    }

    private static Horario horario(Object[] r) {
        LocalDateTime chegada = hora(r[10]);
        var operacao = hora(r[11]);
        var estado = Estado.valueOf((String) r[9]);
        Long espera = chegada == null || estado == Estado.CANCELADO ? null
                : Math.max(0, Duration.between(chegada, operacao == null ? HorarioOperacional.agora() : operacao).toMinutes());
        return new Horario(numero(r[0]), numero(r[1]), (String) r[2], r[3] == null ? Tipo.CARGA : Tipo.RECEBIMENTO,
                numero(r[3] == null ? r[4] : r[3]), (String) r[5], (String) r[6], hora(r[7]), hora(r[8]), estado,
                chegada, operacao, hora(r[12]), espera);
    }
}
