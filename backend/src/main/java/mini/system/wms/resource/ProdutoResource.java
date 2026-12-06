package mini.system.wms.resource;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.PaginaConsulta;
import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest;
import mini.system.wms.api.dto.cadastroProduto.ProdutoResponse;
import mini.system.wms.service.ProdutoService;
import mini.system.wms.service.CargaInicialEstoqueService;
import mini.system.wms.service.OperacaoIdempotente;

/**
 * Endpoints de produto. Os saldos são calculados na resposta; nunca editáveis
 * via CRUD. Exclusão é lógica.
 */
@Transactional
@OperacaoArmazem
@Path("/api/produtos")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Produtos")
public class ProdutoResource {

    private final ProdutoService service;
    @jakarta.inject.Inject CargaInicialEstoqueService cargaInicial;
    @jakarta.inject.Inject OperacaoIdempotente idempotencia;

    public ProdutoResource(ProdutoService service) {
        this.service = service;
    }

    @POST @Path("/carga-inicial") @Consumes("text/csv")
    public Object carregar(String csv, @QueryParam("aplicar") @DefaultValue("false") boolean aplicar,
            @HeaderParam("Idempotency-Key") UUID chave) {
        cargaInicial.exigirSupervisor();
        if (!aplicar) return cargaInicial.processar(csv, false);
        if (csv == null || csv.length() > 1024 * 1024) return cargaInicial.processar(csv, true);
        return idempotencia.executar(chave, List.of("carga-inicial", csv), () -> cargaInicial.processar(csv, true));
    }

    @GET
    @Operation(summary = "Lista produtos, opcionalmente filtrando por ativo")
    public List<ProdutoResponse> listar(@QueryParam("ativo") Boolean ativo) {
        return service.listar(ativo).stream().map(ProdutoResponse::from).toList();
    }

    @GET
    @Path("/paginados")
    public PaginaConsulta<ProdutoResponse> listarPaginados(@QueryParam("ativo") Boolean ativo,
            @QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina,
            @QueryParam("limite") @DefaultValue("50") int limite) {
        return service.listarPagina(ativo, busca, pagina, limite).mapear(ProdutoResponse::from);
    }

    @GET
    @Path("/{id}")
    public ProdutoResponse get(@PathParam("id") Long id) {
        return ProdutoResponse.from(service.get(id));
    }

    @POST
    public Response criar(@Valid CadastroProdutoRequest request) {
        ProdutoResponse response = ProdutoResponse.from(service.criar(request));
        return Response.created(URI.create("/api/produtos/" + response.id())).entity(response).build();
    }

    @PUT
    @Path("/{id}")
    public ProdutoResponse atualizar(@PathParam("id") Long id, @Valid CadastroProdutoRequest request) {
        return ProdutoResponse.from(service.atualizar(id, request));
    }

    @DELETE
    @Path("/{id}")
    @Operation(summary = "Exclusão lógica do produto (ativo = false)")
    public Response deletar(@PathParam("id") Long id) {
        service.deletar(id);
        return Response.noContent().build();
    }

    @POST
    @Path("/{id}/reativar")
    @Operation(summary = "Reativa um produto inativado (ativo = true)")
    public ProdutoResponse reativar(@PathParam("id") Long id) {
        return ProdutoResponse.from(service.reativar(id));
    }
}
