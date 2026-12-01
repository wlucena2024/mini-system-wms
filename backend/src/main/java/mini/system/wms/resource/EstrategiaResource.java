package mini.system.wms.resource;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.transaction.Transactional;
import jakarta.validation.Validator;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.List;
import java.util.Set;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.estrategia.EstrategiaEstoqueDto;
import mini.system.wms.api.dto.estrategia.EstrategiaExpedicaoDto;
import mini.system.wms.api.dto.estrategia.EstrategiaPedidoDto;
import mini.system.wms.api.dto.estrategia.EstrategiaRecebimentoDto;
import mini.system.wms.entity.enums.AreaEstrategia;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.service.EstrategiaService;
import mini.system.wms.service.HistoricoEstrategiaService;
import mini.system.wms.service.HistoricoEstrategiaService.Alteracao;

/**
 * Painel de estratégias por área. O segmento {@code {area}} ∈
 * {estoque, pedido, recebimento, expedicao}; área desconhecida -> 404. O corpo
 * do PUT é desserializado para o DTO correspondente à área e validado.
 */
@Transactional
@OperacaoArmazem
@Path("/api/estrategias")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Estratégias")
public class EstrategiaResource {

    private final EstrategiaService service;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final HistoricoEstrategiaService historico;
    private final ArmazemAutenticado autenticado;
    private final boolean segurancaHabilitada;

    public EstrategiaResource(EstrategiaService service, ObjectMapper objectMapper, Validator validator,
            HistoricoEstrategiaService historico, ArmazemAutenticado autenticado,
            @ConfigProperty(name = "wms.security.enabled", defaultValue = "true") boolean segurancaHabilitada) {
        this.service = service;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.historico = historico;
        this.autenticado = autenticado;
        this.segurancaHabilitada = segurancaHabilitada;
    }

    @GET
    @Path("/{area}")
    @Operation(summary = "Lê a estratégia da área informada")
    public Object get(@PathParam("area") String area) {
        return service.get(service.parseArea(area));
    }

    @PUT
    @Path("/{area}")
    @Operation(summary = "Atualiza a estratégia da área informada")
    public Object atualizar(@PathParam("area") String area, String body) {
        AreaEstrategia areaEnum = service.parseArea(area);
        historico.bloquearAlteracao();
        Object anterior = service.get(areaEnum);
        Object atual = switch (areaEnum) {
            case ESTOQUE -> service.updateEstoque(parse(body, EstrategiaEstoqueDto.class));
            case PEDIDO -> service.updatePedido(parse(body, EstrategiaPedidoDto.class));
            case RECEBIMENTO -> service.updateRecebimento(parse(body, EstrategiaRecebimentoDto.class));
            case EXPEDICAO -> service.updateExpedicao(parse(body, EstrategiaExpedicaoDto.class));
        };
        if (segurancaHabilitada) historico.registrar(areaEnum, autenticado.exigirUsuario().login, anterior, atual);
        return atual;
    }

    @GET
    @Path("/historico")
    public List<Alteracao> historico() {
        return historico.recentes();
    }

    private <T> T parse(String body, Class<T> type) {
        T dto;
        try {
            dto = objectMapper.readValue(body, type);
        } catch (Exception e) {
            throw new jakarta.ws.rs.BadRequestException("Corpo inválido para a estratégia: " + e.getMessage());
        }
        Set<ConstraintViolation<T>> violations = validator.validate(dto);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return dto;
    }
}
