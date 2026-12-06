package mini.system.wms.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import mini.system.wms.entity.VolumeCheckout;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class CargaOperacaoService {
    public enum Evento { COLETA, ENTREGA, OCORRENCIA }
    public record Leitura(@NotBlank @Pattern(regexp = "V[0-9]{8,19}") String codigo) {}
    public record Volume(String codigo, String pedido, LocalDateTime lidoEm, String lidoPor) {}
    public record Carregamento(long cargaId, boolean conferenciaObrigatoria, LocalDateTime concluidoEm, String concluidoPor,
            List<Volume> volumes) {}
    public record EventoTransportadora(@Positive Long cargaId, @NotBlank @Size(max = 120) String rastreio,
            @NotBlank @Size(max = 120) String eventoExternoId, @NotNull Evento evento,
            @Size(max = 255) String observacao, @NotNull OffsetDateTime ocorridoEm) {}
    public record Aceite(long cargaId, String estado, boolean duplicado) {}
    public record EventoRastreio(Evento evento, String observacao, LocalDateTime registradoEm,
            Instant ocorridoEm, boolean daTransportadora) {}
    public record RastreioPedido(long cargaId, String transportadora, String codigo, String estado, List<EventoRastreio> eventos) {}
    private record Estado(String situacao, boolean obrigatoria, LocalDateTime concluidoEm, String concluidoPor) {}

    private static final String VOLUMES = """
            from carga_expedicao x join expedicao e on e.id = x.expedicao_id
            join volume_checkout v on v.pedido_id = e.pedido_id
            """;
    private final EntityManager em;
    private final LoteEstoqueService lotes;
    private final MovimentacaoEstoqueService estoque;
    private final DadosMestresService entidades;

    public CargaOperacaoService(EntityManager em, LoteEstoqueService lotes, MovimentacaoEstoqueService estoque,
            DadosMestresService entidades) {
        this.em = em;
        this.lotes = lotes;
        this.estoque = estoque;
        this.entidades = entidades;
    }

    public Carregamento consultar(long carga) {
        return carregamento(carga, estado(carga, false));
    }

    public RastreioPedido rastreioDoPedido(long pedido) {
        var sessao = em.unwrap(org.hibernate.Session.class);
        var row = sessao.createNativeQuery("""
                select c.id,c.transportadora,c.rastreio,c.estado from expedicao e
                join carga_expedicao x on x.expedicao_id = e.id join carga_transporte c on c.id = x.carga_id
                where e.pedido_id = :pedido
                """, Object[].class).setParameter("pedido", pedido).getSingleResultOrNull();
        if (row == null) return null;
        long carga = numero(row[0]);
        var eventos = sessao.createNativeQuery("""
                select evento,observacao,registrado_em,ocorrido_em,evento_externo_id is not null
                from carga_evento where carga_id = :carga order by id desc
                """, Object[].class).setParameter("carga", carga).setMaxResults(50).getResultList().stream()
                .map(r -> new EventoRastreio(Evento.valueOf((String) r[0]), (String) r[1],
                        horario(r[2]), instante(r[3]), (boolean) r[4])).toList();
        return new RastreioPedido(carga, (String) row[1], (String) row[2], (String) row[3], eventos);
    }

    public Carregamento ler(long carga, String codigo, String usuario) {
        var estado = estado(carga, true);
        exigirAberto(estado);
        long volume;
        try {
            volume = Long.parseLong(codigo.substring(1));
            if (!VolumeCheckout.codigo(volume).equals(codigo)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Leia a etiqueta original do volume.");
        }
        if (em.createNativeQuery("select v.id " + VOLUMES + " where x.carga_id = :carga and v.id = :volume")
                .setParameter("carga", carga).setParameter("volume", volume).getSingleResultOrNull() == null) {
            throw new ConflictException("O volume não pertence a esta carga.");
        }
        em.createNativeQuery("""
                insert into carga_volume_leitura (carga_id,volume_id,lido_por,lido_em)
                values (:carga,:volume,:usuario,:agora)
                on conflict (armazem_id,carga_id,volume_id) do nothing
                """).setParameter("carga", carga).setParameter("volume", volume).setParameter("usuario", usuario)
                .setParameter("agora", HorarioOperacional.agora()).executeUpdate();
        if (!estado.obrigatoria()) {
            em.createNativeQuery("update carga_transporte set conferencia_obrigatoria = true where id = :carga")
                    .setParameter("carga", carga).executeUpdate();
        }
        return consultar(carga);
    }

    public Carregamento concluir(long carga, String usuario) {
        var atual = estado(carga, true);
        if (atual.concluidoEm() != null) return carregamento(carga, atual);
        exigirAberto(atual);
        var carregamento = carregamento(carga, atual);
        if (carregamento.volumes().isEmpty()) throw new ConflictException("A carga não tem volumes com etiqueta.");
        if (carregamento.volumes().stream().anyMatch(v -> v.lidoEm() == null)) {
            throw new ConflictException("Ainda faltam volumes para concluir o carregamento.");
        }
        em.createNativeQuery("""
                update carga_transporte set carregamento_concluido_em = :agora, carregamento_concluido_por = :usuario
                where id = :carga
                """).setParameter("carga", carga).setParameter("usuario", usuario)
                .setParameter("agora", HorarioOperacional.agora()).executeUpdate();
        return consultar(carga);
    }

    public void limparLeituras(long carga, long expedicao) {
        em.createNativeQuery("""
                delete from carga_volume_leitura l using expedicao e, volume_checkout v
                where l.carga_id = :carga and e.id = :expedicao and v.pedido_id = e.pedido_id and v.id = l.volume_id
                """).setParameter("carga", carga).setParameter("expedicao", expedicao).executeUpdate();
    }

    public String registrarManual(long carga, Evento evento, String observacao, String usuario) {
        return registrarEvento(carga, estado(carga, true), evento, normalizar(observacao), usuario, null, null);
    }

    public Aceite registrarTransportadora(Long transportadora, String ator, EventoTransportadora evento) {
        if (transportadora == null) throw new AcessoNegadoException("A credencial precisa estar vinculada à transportadora.");
        var entidade = entidades.consultar(transportadora);
        if (!entidade.ativo() || !entidade.papeis().contains(DadosMestresService.Papel.TRANSPORTADORA)) {
            throw new AcessoNegadoException("A transportadora vinculada à credencial está indisponível.");
        }
        var ids = em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select id from carga_transporte
                where transportadora_id = :transportadora and rastreio = :rastreio
                   and (cast(:id as bigint) is null or id = :id)
                order by id limit 2
                """, Long.class).setParameter("transportadora", transportadora).setParameter("rastreio", evento.rastreio().strip())
                .setParameter("id", evento.cargaId(), Long.class).getResultList();
        if (ids.isEmpty()) throw new EntityNotFoundException("Rastreio não encontrado para esta transportadora.");
        if (ids.size() > 1) throw new ConflictException("Mais de uma carga tem este rastreio. Informe cargaId.");
        long carga = ids.getFirst();
        var estado = estado(carga, true);
        if (em.createNativeQuery("""
                select id from carga_transporte where id = :carga and rastreio = :rastreio and transportadora_id = :transportadora
                """).setParameter("carga", carga).setParameter("rastreio", evento.rastreio().strip())
                .setParameter("transportadora", transportadora).getSingleResultOrNull() == null) {
            throw new ConflictException("O rastreio da carga mudou. Consulte o identificador antes de repetir.");
        }
        String externo = evento.eventoExternoId().strip();
        String observacao = normalizar(evento.observacao());
        Instant ocorridoEm = evento.ocorridoEm().toInstant();
        var duplicado = em.createNativeQuery("""
                select evento = :evento and observacao = :observacao and ocorrido_em = :ocorrido
                from carga_evento where carga_id = :carga and evento_externo_id = :externo
                """).setParameter("evento", evento.evento().name()).setParameter("observacao", observacao)
                .setParameter("ocorrido", ocorridoEm).setParameter("carga", carga).setParameter("externo", externo)
                .getSingleResultOrNull();
        if (Boolean.TRUE.equals(duplicado)) return new Aceite(carga, estado.situacao(), true);
        if (Boolean.FALSE.equals(duplicado)) throw new ConflictException("O identificador externo já foi usado para outro evento.");

        String novo = registrarEvento(carga, estado, evento.evento(), observacao, ator, ocorridoEm, externo);
        return new Aceite(carga, novo, false);
    }

    private String registrarEvento(long carga, Estado estado, Evento evento, String observacao, String usuario,
            Instant ocorridoEm, String externo) {
        String antes = estado.situacao();
        boolean daTransportadora = externo != null;
        String depois = switch (evento) {
            case COLETA -> {
                if (daTransportadora && !"PREPARADA".equals(antes)) yield antes;
                if (!"PREPARADA".equals(antes) || em.createNativeQuery("select 1 from carga_expedicao where carga_id = :carga")
                        .setParameter("carga", carga).setMaxResults(1).getResultList().isEmpty()) {
                    throw new ConflictException("A coleta exige uma carga preparada com expedições.");
                }
                if (estado.obrigatoria() && estado.concluidoEm() == null
                        && !carregamento(carga, estado).volumes().isEmpty()) {
                    throw new ConflictException("Conclua a conferência de carregamento antes de registrar a coleta.");
                }
                exigirCargaSemLoteBloqueado(carga);
                yield "COLETADA";
            }
            case ENTREGA -> {
                if (daTransportadora && "ENTREGUE".equals(antes)) yield antes;
                if (!"COLETADA".equals(antes)) throw new ConflictException("Registre a coleta antes da entrega.");
                yield "ENTREGUE";
            }
            case OCORRENCIA -> {
                if (observacao.isBlank()) throw new BusinessException("Descreva a ocorrência.");
                yield antes;
            }
        };
        if (!depois.equals(antes)) {
            em.createNativeQuery("update carga_transporte set estado = :estado where id = :carga")
                    .setParameter("estado", depois).setParameter("carga", carga).executeUpdate();
        }
        em.unwrap(org.hibernate.Session.class).createNativeMutationQuery("""
                insert into carga_evento (carga_id,evento,observacao,registrado_em,registrado_por,ocorrido_em,evento_externo_id)
                values (:carga,:evento,:observacao,:agora,:usuario,:ocorrido,:externo)
                """).setParameter("carga", carga).setParameter("evento", evento.name()).setParameter("observacao", observacao)
                .setParameter("agora", HorarioOperacional.agora()).setParameter("usuario", usuario)
                .setParameter("ocorrido", ocorridoEm, Instant.class).setParameter("externo", externo, String.class).executeUpdate();
        return depois;
    }

    private void exigirCargaSemLoteBloqueado(long carga) {
        var documentos = em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select e.id,e.pedido_id from carga_expedicao x join expedicao e on e.id = x.expedicao_id
                where x.carga_id = :carga
                """, Object[].class).setParameter("carga", carga).getResultList();
        var produtos = em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select distinct i.produto_id from carga_expedicao x join expedicao e on e.id = x.expedicao_id
                join pedido_item i on i.pedido_id = e.pedido_id join produto p on p.id = i.produto_id
                where x.carga_id = :carga and p.controla_lote
                """, Long.class).setParameter("carga", carga).getResultList();
        estoque.lockProdutos(produtos);
        for (var documento : documentos) {
            lotes.exigirExpedicaoSemBloqueio(numero(documento[0]));
            lotes.exigirPedidoSemBloqueio(numero(documento[1]));
        }
    }

    private Carregamento carregamento(long carga, Estado estado) {
        var volumes = em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select v.id,p.numero,l.lido_em,l.lido_por
                """ + VOLUMES + """
                join pedido p on p.id = e.pedido_id
                left join carga_volume_leitura l on l.carga_id = x.carga_id and l.volume_id = v.id
                where x.carga_id = :carga order by p.numero,v.id
                """, Object[].class).setParameter("carga", carga).getResultList().stream()
                .map(r -> new Volume(VolumeCheckout.codigo(numero(r[0])), (String) r[1], horario(r[2]), (String) r[3])).toList();
        return new Carregamento(carga, estado.obrigatoria(), estado.concluidoEm(), estado.concluidoPor(), volumes);
    }

    private Estado estado(long carga, boolean bloquear) {
        var row = (Object[]) em.createNativeQuery("""
                select estado,conferencia_obrigatoria,carregamento_concluido_em,carregamento_concluido_por
                from carga_transporte where id = :carga
                """ + (bloquear ? " for update" : "")).setParameter("carga", carga).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Carga não encontrada.");
        return new Estado((String) row[0], (boolean) row[1], horario(row[2]), (String) row[3]);
    }

    private static void exigirAberto(Estado estado) {
        if (!"PREPARADA".equals(estado.situacao()) || estado.concluidoEm() != null) {
            throw new ConflictException("O carregamento já foi concluído.");
        }
    }

    private static String normalizar(String texto) { return texto == null ? "" : texto.strip(); }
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
