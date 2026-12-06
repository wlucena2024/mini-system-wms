package mini.system.wms.resource;

import static mini.system.wms.integracao.IntegracaoTipos.*;

import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import mini.system.wms.integracao.IntegracaoCredenciais;
import mini.system.wms.integracao.IntegracaoDestinos;
import mini.system.wms.integracao.IntegracaoLogs;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.DadosMestresService;

@Path("/api/integracoes")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@OperacaoArmazem
@Transactional
public class IntegracoesResource {
    private final IntegracaoCredenciais credenciais;
    private final IntegracaoDestinos destinos;
    private final IntegracaoLogs logs;
    private final ArmazemAutenticado autenticado;
    @jakarta.inject.Inject DadosMestresService entidades;

    public IntegracoesResource(IntegracaoCredenciais credenciais, IntegracaoDestinos destinos, IntegracaoLogs logs,
            ArmazemAutenticado autenticado) {
        this.credenciais = credenciais;
        this.destinos = destinos;
        this.logs = logs;
        this.autenticado = autenticado;
    }

    @GET @Path("/credenciais")
    public List<Chave> listarCredenciais() { return credenciais.listar(); }

    @GET @Path("/transportadoras")
    public List<DadosMestresService.Opcao> transportadoras(@QueryParam("busca") String busca,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return entidades.opcoes(DadosMestresService.Papel.TRANSPORTADORA, busca, pagina);
    }

    @POST @Path("/credenciais")
    public Response criarCredencial(@NotNull @Valid NovaChave nova) {
        var criada = credenciais.criar(autenticado.exigirUsuario().armazem.id, nova);
        return Response.status(201).header("Cache-Control", "no-store").entity(criada).build();
    }

    @PUT @Path("/credenciais/{id}")
    public Chave editarCredencial(@PathParam("id") UUID id, @NotNull @Valid NovaChave dados) {
        return credenciais.editar(id, dados);
    }

    @POST @Path("/credenciais/{id}/revogar") @Consumes(MediaType.WILDCARD)
    public void revogar(@PathParam("id") UUID id) { credenciais.revogar(id); }

    @GET @Path("/destinos")
    public List<Destino> listarDestinos() { return destinos.listar(); }

    @POST @Path("/destinos")
    public Response cadastrar(@NotNull @Valid EditarDestino destino) {
        return Response.status(201).entity(destinos.salvar(null, destino)).build();
    }

    @PUT @Path("/destinos/{id}")
    public Destino editar(@PathParam("id") long id, @NotNull @Valid EditarDestino destino) {
        return destinos.salvar(id, destino);
    }

    @DELETE @Path("/destinos/{id}") @Consumes(MediaType.WILDCARD)
    public void excluir(@PathParam("id") long id) { destinos.excluir(id); }

    @GET @Path("/logs")
    public List<Log> consultar(@QueryParam("direcao") Direcao direcao, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return logs.listar(direcao, pagina);
    }

    @GET @Path("/logs/{id}")
    public Log detalheLog(@PathParam("id") long id) { return logs.detalhe(id); }
}
