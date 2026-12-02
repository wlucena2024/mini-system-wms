package mini.system.wms.resource;

import java.util.List;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.EnderecamentoService;

@Transactional
@OperacaoArmazem
@Path("/api/enderecos")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EnderecoEstoqueResource {
    private final EnderecamentoService servico;

    public EnderecoEstoqueResource(EnderecamentoService servico) {
        this.servico = servico;
    }

    @GET
    public List<EnderecamentoService.Endereco> listar() {
        return servico.enderecos();
    }

    @POST
    public EnderecamentoService.Endereco cadastrar(@NotNull @Valid EnderecamentoService.Cadastro request) {
        return servico.cadastrar(request);
    }

    @GET
    @Path("/produtos/{id}")
    public List<EnderecamentoService.Saldo> saldos(@PathParam("id") Long id) {
        return servico.saldos(id);
    }

    @GET
    @Path("/produtos/{id}/historico")
    public List<EnderecamentoService.Movimento> historico(@PathParam("id") Long id) {
        return servico.historico(id);
    }

    @POST
    @Path("/movimentar")
    public void movimentar(@NotNull @Valid EnderecamentoService.Movimentacao request) {
        servico.movimentar(request);
    }
}