package mini.system.wms.resource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.hibernate.Session;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.EstrategiaService;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/dashboard/metas")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MetasDashboardResource {
    public enum Area { PEDIDOS, RECEBIMENTO, SEPARACAO, CONFERENCIA, EXPEDICAO, ESTOQUE, TRANSPORTE, FINANCEIRO }
    public record Edicao(@NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal objetivo,
            @NotNull @PositiveOrZero Long versao) {}
    public record Meta(BigDecimal objetivo, long versao, String alteradaPor) {}
    public record Dia(LocalDate data, BigDecimal realizado) {}
    public record Encerramento(@NotNull @PositiveOrZero Long versao, @Size(max = 1000) String justificativa) {}
    public record Fechamento(LocalDateTime registradoEm, String registradoPor, String justificativa) {}
    public record Comparacao(String mes, BigDecimal objetivo, BigDecimal realizado) {}
    public record Painel(Area area, String mes, LocalDate ate, boolean podeEditar, Meta meta,
            BigDecimal realizado, List<Dia> dias, boolean podeFechar, Fechamento fechamento, List<Comparacao> comparacao) {}

    private static final String ENTREGA = "coalesce(ev.ocorrido_em at time zone 'America/Sao_Paulo', ev.registrado_em)";
    private static final TypeReference<List<Dia>> DIAS = new TypeReference<>() {};
    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final EstrategiaService estrategias;
    private final ObjectMapper json;

    public MetasDashboardResource(EntityManager em, ArmazemAutenticado autenticado, EstrategiaService estrategias, ObjectMapper json) {
        this.em = em;
        this.autenticado = autenticado;
        this.estrategias = estrategias;
        this.json = json;
    }

    @GET @Path("/{area}")
    public Painel consultar(@PathParam("area") Area area, @QueryParam("mes") String mes) {
        Usuario usuario = autenticado.exigirUsuario();
        YearMonth periodo = periodo(mes);
        LocalDate inicio = periodo.atDay(1);
        LocalDate hoje = HorarioOperacional.hoje();
        LocalDate ate = periodo.atEndOfMonth().isBefore(hoje) ? periodo.atEndOfMonth() : hoje;
        var linha = em.unwrap(Session.class).createNativeQuery("""
                select objetivo, versao, alterada_por, fechada_em, fechada_por, justificativa, realizado_fechado,
                    cast(dias_fechados as text) from meta_dashboard
                where armazem_id = :unidade and area = :area and mes = :mes
                """, Object[].class).setParameter("unidade", usuario.armazem.id)
                .setParameter("area", area.name()).setParameter("mes", inicio).getSingleResultOrNull();
        Meta meta = linha == null ? null : new Meta((BigDecimal) linha[0], ((Number) linha[1]).longValue(), (String) linha[2]);
        Fechamento fechamento = meta == null || linha[3] == null ? null : new Fechamento(
                linha[3] instanceof java.sql.Timestamp data ? data.toLocalDateTime() : (LocalDateTime) linha[3],
                (String) linha[4], (String) linha[5]);
        List<Dia> dias = fechamento != null ? lerDias((String) linha[7])
                : (ate.isBefore(inicio) ? List.of() : realizados(area, usuario.armazem.id, inicio, ate.plusDays(1)));
        BigDecimal realizado = fechamento != null ? (BigDecimal) linha[6]
                : dias.stream().map(Dia::realizado).reduce(BigDecimal.ZERO, BigDecimal::add);
        var comparacao = em.unwrap(Session.class).createNativeQuery("""
                select to_char(mes, 'YYYY-MM'), objetivo, realizado_fechado from meta_dashboard
                where armazem_id = :unidade and area = :area and mes < :mes and fechada_em is not null
                order by mes desc
                """, Object[].class).setParameter("unidade", usuario.armazem.id).setParameter("area", area.name())
                .setParameter("mes", inicio).setMaxResults(6).getResultList().stream()
                .map(l -> new Comparacao((String) l[0], (BigDecimal) l[1], (BigDecimal) l[2])).toList();
        boolean editar = podeEditar(usuario) && fechamento == null;
        return new Painel(area, periodo.toString(), ate, editar, meta, realizado, dias,
                editar && meta != null && periodo.atEndOfMonth().isBefore(hoje), fechamento, comparacao);
    }

    @PUT @Path("/{area}")
    public Painel salvar(@PathParam("area") Area area, @QueryParam("mes") String mes, @NotNull @Valid Edicao dados) {
        Usuario usuario = autenticado.exigirUsuario();
        if (!podeEditar(usuario)) {
            throw new AcessoNegadoException("Somente o supervisor titular ou delegado pode alterar metas.");
        }
        if (area != Area.FINANCEIRO && dados.objetivo().stripTrailingZeros().scale() > 0) {
            throw new BusinessException("Informe uma meta em números inteiros para esta área.");
        }
        YearMonth periodo = periodo(mes);
        String sql = dados.versao() == 0 ? """
                insert into meta_dashboard (armazem_id, area, mes, objetivo, alterada_em, alterada_por)
                values (:unidade, :area, :mes, :objetivo, :agora, :usuario)
                on conflict (armazem_id, area, mes) do nothing
                """ : """
                update meta_dashboard set objetivo = :objetivo, versao = versao + 1,
                    alterada_em = :agora, alterada_por = :usuario
                where armazem_id = :unidade and area = :area and mes = :mes and versao = :versao and fechada_em is null
                """;
        var alteracao = em.createNativeQuery(sql).setParameter("unidade", usuario.armazem.id)
                .setParameter("area", area.name()).setParameter("mes", periodo.atDay(1))
                .setParameter("objetivo", dados.objetivo()).setParameter("agora", HorarioOperacional.agora())
                .setParameter("usuario", usuario.login);
        if (dados.versao() != 0) alteracao.setParameter("versao", dados.versao());
        if (alteracao.executeUpdate() != 1) {
            throw new ConflictException("A meta foi alterada. Consulte o valor atual e tente novamente.");
        }
        return consultar(area, periodo.toString());
    }

    @PUT @Path("/{area}/fechamento")
    public Painel fechar(@PathParam("area") Area area, @QueryParam("mes") String mes, @NotNull @Valid Encerramento dados)
            throws JsonProcessingException {
        Usuario usuario = autenticado.exigirUsuario();
        if (!podeEditar(usuario)) throw new AcessoNegadoException("Somente a supervisão pode fechar metas.");
        YearMonth periodo = periodo(mes);
        if (!periodo.atEndOfMonth().isBefore(HorarioOperacional.hoje())) {
            throw new BusinessException("O fechamento fica disponível após o fim do mês.");
        }
        var painel = consultar(area, periodo.toString());
        if (painel.fechamento() != null) {
            if (painel.meta().versao() - 1 == dados.versao()
                    && java.util.Objects.equals(painel.fechamento().justificativa(), limpar(dados.justificativa()))) return painel;
            throw new ConflictException("A meta deste mês já foi fechada.");
        }
        if (painel.meta() == null) throw new BusinessException("Defina a meta antes de fechar o mês.");
        if (painel.meta().versao() != dados.versao()) throw new ConflictException("A meta mudou. Abra o mês novamente.");
        String justificativa = limpar(dados.justificativa());
        if (painel.realizado().compareTo(painel.meta().objetivo()) < 0 && justificativa == null) {
            throw new BusinessException("Informe o motivo de o resultado ter ficado abaixo da meta.");
        }
        int mudou = em.createNativeQuery("""
                update meta_dashboard set fechada_em = :agora, fechada_por = :usuario, realizado_fechado = :realizado,
                    dias_fechados = cast(:dias as jsonb), justificativa = :justificativa, versao = versao + 1
                where armazem_id = :unidade and area = :area and mes = :mes and versao = :versao and fechada_em is null
                """).setParameter("unidade", usuario.armazem.id).setParameter("area", area.name())
                .setParameter("mes", periodo.atDay(1)).setParameter("versao", dados.versao())
                .setParameter("agora", HorarioOperacional.agora()).setParameter("usuario", usuario.login)
                .setParameter("realizado", painel.realizado()).setParameter("dias", json.writeValueAsString(painel.dias()))
                .setParameter("justificativa", justificativa).executeUpdate();
        if (mudou == 0) throw new ConflictException("A meta mudou. Abra o mês novamente.");
        return consultar(area, periodo.toString());
    }

    private List<Dia> lerDias(String valor) {
        try {
            return json.readValue(valor, DIAS);
        } catch (JsonProcessingException erro) {
            throw new IllegalStateException("Histórico mensal de metas ilegível.", erro);
        }
    }

    private static String limpar(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip();
    }

    private List<Dia> realizados(Area area, long unidade, LocalDate inicio, LocalDate fim) {
        String sql = switch (area) {
            case PEDIDOS -> contagem("pedido p", "p", "p.data", "p.status <> 'CANCELADO'");
            case RECEBIMENTO -> contagem("recebimento r", "r", "r.confirmado_em", "r.status = 'CONFIRMADO'");
            case SEPARACAO -> contagem("pedido p", "p", "p.separado_em", "p.status <> 'CANCELADO'");
            case EXPEDICAO -> contagem("expedicao e", "e", "e.expedido_em", "e.status = 'EXPEDIDO'");
            case ESTOQUE -> contagem("inventario i", "i", "i.aprovadoem", "i.canceladoem is null");
            case TRANSPORTE -> contagem("carga_evento ev", "ev", ENTREGA, "ev.evento = 'ENTREGA'");
            case CONFERENCIA -> """
                    select cast(fim as date), cast(count(*) as numeric) from (
                        select p.checkout_em as fim from pedido p
                        where p.armazem_id = :unidade and p.status <> 'CANCELADO'
                            and p.checkout_em >= :inicio and p.checkout_em < :fim
                        union all
                        select e.expedido_em from expedicao e join pedido p on p.id = e.pedido_id
                        where e.armazem_id = :unidade and e.status = 'EXPEDIDO' and p.checkout_em is null
                            and e.expedido_em >= :inicio and e.expedido_em < :fim
                            and coalesce(p.fluxo_saida, :fluxoPadrao) = 'CONFERENCIA_ITEM'
                            and exists (select 1 from leitura_saida l where l.armazem_id = p.armazem_id
                                and l.pedido_id = p.id and l.etapa = 'EXPEDICAO')
                    ) conferencias group by 1 order by 1
                    """;
            case FINANCEIRO -> """
                    select p.data, sum(i.quantidade * i.valor_unitario) from pedido p
                    join pedido_item i on i.armazem_id = p.armazem_id and i.pedido_id = p.id
                    where p.armazem_id = :unidade and p.data >= :inicio and p.data < :fim
                        and p.status in ('RESERVADO', 'BAIXADO', 'EXPEDIDO')
                    group by p.data order by p.data
                    """;
        };
        var consulta = em.unwrap(Session.class).createNativeQuery(sql, Object[].class).setParameter("unidade", unidade)
                .setParameter("inicio", inicio).setParameter("fim", fim);
        if (area == Area.CONFERENCIA) consulta.setParameter("fluxoPadrao", estrategias.fluxoSaida(null).name());
        return consulta.getResultList().stream().map(linha -> new Dia(
                linha[0] instanceof java.sql.Date data ? data.toLocalDate() : (LocalDate) linha[0],
                (BigDecimal) linha[1])).toList();
    }

    private static String contagem(String tabela, String alias, String data, String filtro) {
        return """
                select cast(%s as date), cast(count(*) as numeric) from %s
                where %s.armazem_id = :unidade and %s and %s >= :inicio and %s < :fim
                group by 1 order by 1
                """.formatted(data, tabela, alias, filtro, data, data);
    }

    private static boolean podeEditar(Usuario usuario) {
        return usuario.perfil == PerfilUsuario.SUPERVISOR
                || (usuario.perfil == PerfilUsuario.OPERADOR && usuario.gerenciaUsuarios);
    }

    private static YearMonth periodo(String mes) {
        if (mes == null) return YearMonth.from(HorarioOperacional.hoje());
        try {
            var periodo = YearMonth.parse(mes);
            if (periodo.getYear() > 0 && periodo.getYear() <= 9999) return periodo;
        } catch (DateTimeParseException e) {
            // A API usa o mesmo formato do seletor de mês.
        }
        throw new BusinessException("Informe um mês válido no formato AAAA-MM.");
    }
}
