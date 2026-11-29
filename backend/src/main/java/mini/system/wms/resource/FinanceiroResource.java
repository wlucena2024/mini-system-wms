package mini.system.wms.resource;

import java.time.LocalDate;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.financeiro.ResumoFinanceiroResponse;
import mini.system.wms.service.FinanceiroService;

/**
 * Endpoint do resumo financeiro (dinheiro movimentado) por período.
 */
@Transactional
@OperacaoArmazem
@Path("/api/financeiro")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Financeiro")
public class FinanceiroResource {

    private final FinanceiroService service;

    public FinanceiroResource(FinanceiroService service) {
        this.service = service;
    }

    @GET
    @Path("/resumo")
    @Operation(summary = "Entradas (recebimentos confirmados) e vendas (pedidos efetivos) em R$ no período")
    public ResumoFinanceiroResponse resumo(
            @QueryParam("inicio") LocalDate inicio,
            @QueryParam("fim") LocalDate fim) {
        return service.resumo(inicio, fim);
    }
}
