package mini.system.wms.resource;

import java.time.LocalDateTime;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.service.CargaOperacaoService;
import mini.system.wms.service.CargaOperacaoService.Evento;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/cargas")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class CargaTransporteResource {
    public record Criacao(@Size(max = 120) String transportadora, @Positive Long transportadoraId, @Size(max = 120) String rastreio,
            @NotEmpty List<@NotNull Long> expedicoes) {}
    public record Registro(@NotNull Evento evento, @Size(max = 255) String observacao) {}
    public record Rastreio(@NotBlank @Size(max = 120) String codigo) {}
    public record Carga(long id, String transportadora, String rastreio, String estado, long expedicoes,
            long volumes, LocalDateTime criadoEm, Long transportadoraId) {}
    public record Documento(long id, String pedido, String transportadora, long volumes) {}
    public record Historico(Evento evento, String observacao, LocalDateTime registradoEm, String registradoPor,
            Instant ocorridoEm, String eventoExternoId) {}
    public record Detalhe(Carga carga, List<Documento> expedicoes, List<Historico> eventos,
            CargaOperacaoService.Carregamento carregamento) {}
    public record VinculoPedido(Long cargaId) {}

    private static final String RESUMO = """
            select c.id, c.transportadora, c.rastreio, c.estado, count(distinct x.expedicao_id),
                count(v.id), c.criado_em, c.transportadora_id
            from carga_transporte c left join carga_expedicao x on x.carga_id = c.id
            left join expedicao e on e.id = x.expedicao_id left join volume_checkout v on v.pedido_id = e.pedido_id
            """;

    private static final String DOCUMENTOS = """
            select e.id, p.numero, e.transportadora, (select count(*) from volume_checkout v
                    where v.pedido_id = p.id)
            from expedicao e join pedido p on p.id = e.pedido_id
            """;

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final OperacaoIdempotente idempotencia;
    @jakarta.inject.Inject mini.system.wms.service.DadosMestresService entidades;
    @jakarta.inject.Inject CargaOperacaoService operacao;

    public CargaTransporteResource(EntityManager em, ArmazemAutenticado autenticado, OperacaoIdempotente idempotencia) {
        this.em = em;
        this.autenticado = autenticado;
        this.idempotencia = idempotencia;
    }

    @GET
    @SuppressWarnings("unchecked")
    public List<Carga> listar(@QueryParam("pagina") @DefaultValue("0") int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        List<Object[]> rows = em.createNativeQuery(RESUMO + " group by c.id order by c.id desc")
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(CargaTransporteResource::carga).toList();
    }

    @GET
    @Path("/expedicoes")
    @SuppressWarnings("unchecked")
    public List<Documento> disponiveis() {
        List<Object[]> rows = em.createNativeQuery(DOCUMENTOS + """
                where e.status = 'EXPEDIDO' and not exists
                    (select 1 from carga_expedicao x where x.expedicao_id = e.id)
                order by e.id desc
                """).getResultList();
        return rows.stream().map(CargaTransporteResource::documento).toList();
    }

    @GET
    @Path("/pedidos/{id}")
    public VinculoPedido porPedido(@PathParam("id") long id) {
        var carga = em.createNativeQuery("""
                select x.carga_id from carga_expedicao x join expedicao e on e.id = x.expedicao_id where e.pedido_id = :id
                """).setParameter("id", id).getSingleResultOrNull();
        return new VinculoPedido(carga == null ? null : numero(carga));
    }

    @GET
    @Path("/{id}")
    @SuppressWarnings("unchecked")
    public Detalhe consultar(@PathParam("id") long id) {
        var resumo = (Object[]) em.createNativeQuery(RESUMO + " where c.id = :id group by c.id")
                .setParameter("id", id).getSingleResultOrNull();
        if (resumo == null) throw new EntityNotFoundException("Carga não encontrada.");
        List<Object[]> expedicoes = em.createNativeQuery(DOCUMENTOS + """
                join carga_expedicao x on x.expedicao_id = e.id where x.carga_id = :id order by e.id
                """).setParameter("id", id).getResultList();
        List<Object[]> eventos = em.createNativeQuery("""
                select evento,observacao,registrado_em,registrado_por,ocorrido_em,evento_externo_id
                from carga_evento where carga_id = :id order by id
                """).setParameter("id", id).getResultList();
        return new Detalhe(carga(resumo), expedicoes.stream().map(CargaTransporteResource::documento).toList(),
                eventos.stream().map(r -> new Historico(Evento.valueOf((String) r[0]), (String) r[1],
                        horario(r[2]), (String) r[3], instante(r[4]), (String) r[5])).toList(), operacao.consultar(id));
    }

    @PUT @Path("/{id}/rastreio")
    public Detalhe definirRastreio(@PathParam("id") long id, @NotNull @Valid Rastreio dados) {
        if (!autenticado.ehSupervisor()) {
            throw new mini.system.wms.exception.AcessoNegadoException("Definir rastreio exige um supervisor.");
        }
        var carga = bloquear(id);
        String codigo = dados.codigo().strip();
        if (!codigo.equals(carga[4])) {
            if (!em.createNativeQuery("select 1 from carga_evento where carga_id = :id and evento_externo_id is not null")
                    .setParameter("id", id).setMaxResults(1).getResultList().isEmpty()) {
                throw new ConflictException("O código de rastreio está vinculado ao histórico da transportadora.");
            }
            em.createNativeQuery("update carga_transporte set rastreio = :codigo where id = :id")
                    .setParameter("codigo", codigo).setParameter("id", id).executeUpdate();
        }
        return consultar(id);
    }

    @GET @Path("/{id}/carregamento")
    public CargaOperacaoService.Carregamento carregamento(@PathParam("id") long id) { return operacao.consultar(id); }

    @POST @Path("/{id}/carregamento/ler")
    public Object lerVolume(@PathParam("id") long id, @NotNull @Valid CargaOperacaoService.Leitura dados,
            @HeaderParam("Idempotency-Key") UUID chave) {
        var usuario = autenticado.exigirUsuario();
        return idempotencia.executar(chave, List.of("carga-ler", usuario.id, id, dados),
                () -> operacao.ler(id, dados.codigo(), usuario.login));
    }

    @POST @Path("/{id}/carregamento/concluir") @Consumes(MediaType.WILDCARD)
    public CargaOperacaoService.Carregamento concluirCarregamento(@PathParam("id") long id) {
        return operacao.concluir(id, autenticado.exigirUsuario().login);
    }

    @POST
    public Object criar(@NotNull @Valid Criacao request, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("carga-transporte", request), () -> {
            String transportadora = request.transportadoraId() == null ? request.transportadora()
                    : entidades.nomeAtivo(request.transportadoraId(), mini.system.wms.service.DadosMestresService.Papel.TRANSPORTADORA);
            if (transportadora == null || transportadora.isBlank()) throw new BusinessException("Informe a transportadora.");
            String nome = transportadora.strip();
            long id = numero(em.createNativeQuery("""
                    insert into carga_transporte (transportadora, transportadora_id, rastreio, criado_em)
                    values (:transportadora, cast(:entidade as bigint), cast(:rastreio as varchar), :agora) returning id
                    """).setParameter("transportadora", nome).setParameter("entidade", request.transportadoraId())
                    .setParameter("rastreio", request.rastreio() == null ? null : request.rastreio().strip())
                    .setParameter("agora", HorarioOperacional.agora()).getSingleResult());
            request.expedicoes().stream().distinct().sorted().forEach(expedicao -> incluir(id, expedicao, nome, request.transportadoraId()));
            return id;
        });
    }

    @POST
    @Path("/{id}/expedicoes/{expedicao}")
    public void adicionar(@PathParam("id") long id, @PathParam("expedicao") long expedicao) {
        var carga = preparada(id);
        incluir(id, expedicao, (String) carga[1], carga[2] == null ? null : numero(carga[2]));
    }

    @DELETE
    @Path("/{id}/expedicoes/{expedicao}")
    public void remover(@PathParam("id") long id, @PathParam("expedicao") long expedicao) {
        preparada(id);
        operacao.limparLeituras(id, expedicao);
        em.createNativeQuery("delete from carga_expedicao where carga_id = :id and expedicao_id = :expedicao")
                .setParameter("id", id).setParameter("expedicao", expedicao).executeUpdate();
    }

    @POST
    @Path("/{id}/eventos")
    public Object evento(@PathParam("id") long id, @NotNull @Valid Registro registro, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("carga-evento", id, registro), () -> operacao.registrarManual(
                id, registro.evento(), registro.observacao(), autenticado.exigirUsuario().login));
    }

    private void incluir(long carga, long expedicao, String transportadora, Long transportadoraId) {
        var documento = em.find(Expedicao.class, expedicao, LockModeType.PESSIMISTIC_WRITE);
        if (documento == null) throw new EntityNotFoundException("Expedição não encontrada.");
        if (documento.status != StatusExpedicao.EXPEDIDO) throw new ConflictException("Inclua somente expedições concluídas.");
        boolean diferente = transportadoraId != null && documento.transportadoraId != null
                ? !transportadoraId.equals(documento.transportadoraId)
                : documento.transportadora != null && !documento.transportadora.isBlank()
                    && !documento.transportadora.strip().equalsIgnoreCase(transportadora);
        if (diferente) {
            throw new ConflictException("A expedição pertence a outra transportadora.");
        }
        int inseridos = em.createNativeQuery("""
                insert into carga_expedicao (carga_id, expedicao_id) values (:carga, :expedicao)
                on conflict (armazem_id, expedicao_id) do nothing
                """).setParameter("carga", carga).setParameter("expedicao", expedicao).executeUpdate();
        if (inseridos == 0) throw new ConflictException("A expedição já está vinculada a uma carga.");
    }

    private Object[] preparada(long id) {
        var carga = bloquear(id);
        if (!"PREPARADA".equals(carga[0])) throw new ConflictException("A carga já foi coletada.");
        if (carga[3] != null) throw new ConflictException("O carregamento da carga já foi concluído.");
        return carga;
    }

    private Object[] bloquear(long id) {
        var carga = (Object[]) em.createNativeQuery("""
                select estado,transportadora,transportadora_id,carregamento_concluido_em,rastreio
                from carga_transporte where id = :id for update
                """)
                .setParameter("id", id).getSingleResultOrNull();
        if (carga == null) throw new EntityNotFoundException("Carga não encontrada.");
        return carga;
    }

    private static Carga carga(Object[] r) {
        return new Carga(numero(r[0]), (String) r[1], (String) r[2], (String) r[3], numero(r[4]), numero(r[5]), horario(r[6]), r[7] == null ? null : numero(r[7]));
    }

    private static Documento documento(Object[] r) {
        return new Documento(numero(r[0]), (String) r[1], (String) r[2], numero(r[3]));
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }
    private static LocalDateTime horario(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }

    private static Instant instante(Object valor) {
        if (valor instanceof OffsetDateTime data) return data.toInstant();
        if (valor instanceof java.sql.Timestamp ts) return ts.toInstant();
        return (Instant) valor;
    }
}
