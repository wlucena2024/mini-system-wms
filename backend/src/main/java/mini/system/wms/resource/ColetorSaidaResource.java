package mini.system.wms.resource;

import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Documento;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ColetorSaidaService;
import mini.system.wms.service.CheckoutService;
import mini.system.wms.service.EstrategiaService;
import mini.system.wms.service.ExpedicaoService;

@Transactional
@OperacaoArmazem
@Path("/api/expedicoes/coletor")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ColetorSaidaResource {
    @jakarta.inject.Inject
    mini.system.wms.service.OperacaoIdempotente idempotencia;

    private final ColetorSaidaService coletor;
    private final ExpedicaoService expedicoes;
    private final EstrategiaService estrategias;
    private final CheckoutService checkout;

    public ColetorSaidaResource(ColetorSaidaService coletor, ExpedicaoService expedicoes, EstrategiaService estrategias,
            CheckoutService checkout) {
        this.coletor = coletor;
        this.expedicoes = expedicoes;
        this.estrategias = estrategias;
        this.checkout = checkout;
    }

    public record Status(boolean ativo, boolean checkoutAtivo, boolean checkoutDisponivel) {}
    public record Leitura(@NotNull @Pattern(regexp = "[0-9]{1,32}|V[0-9]{1,19}") String codigo, Long enderecoId, Long saldoLoteId) {}

    @GET
    @Path("/status")
    public Status status() {
        boolean disponivel = checkout.disponivel();
        return new Status(disponivel || estrategias.coletoresSaidaDisponiveis(), estrategias.checkoutAtivo(), disponivel);
    }

    @GET
    @Path("/{etapa}")
    public List<Documento> listar(@PathParam("etapa") String etapa) {
        return coletor.listar(etapaAtiva(etapa));
    }

    @GET
    @Path("/{etapa}/{id}")
    public ColetorSaidaResponse detalhes(@PathParam("etapa") String etapa, @PathParam("id") Long id) {
        return coletor.detalhes(etapaAtiva(etapa), id);
    }

    @POST
    @Path("/{etapa}/{id}/ler")
    public Object ler(@PathParam("etapa") String etapa, @PathParam("id") Long id,
            @NotNull @Valid Leitura leitura, @jakarta.ws.rs.HeaderParam("Idempotency-Key") java.util.UUID chave) {
        var etapaValidada = etapaAtiva(etapa);
        return idempotencia.executar(chave, List.of("saida", etapaValidada, id, leitura), () ->
                coletor.ler(etapaValidada, id, leitura.codigo(), autenticado.exigirUsuario().login, leitura.enderecoId(), leitura.saldoLoteId()));
    }

    @POST
    @Path("/{etapa}/{id}/desfazer/{produtoId}")
    public ColetorSaidaResponse desfazer(@PathParam("etapa") String etapa, @PathParam("id") Long id,
            @PathParam("produtoId") Long produtoId) {
        return coletor.desfazer(etapaAtiva(etapa), id, produtoId);
    }

    @POST
    @Path("/{etapa}/{id}/concluir")
    public void concluir(@PathParam("etapa") String etapa, @PathParam("id") Long id) {
        if (etapaAtiva(etapa) == EtapaSaida.SEPARACAO) {
            coletor.concluirSeparacao(id);
        } else {
            expedicoes.expedir(id);
        }
    }

    private EtapaSaida etapaAtiva(String etapa) {
        if (!estrategias.coletoresSaidaDisponiveis() && !checkout.disponivel()) {
            throw new AcessoNegadoException("Ative os coletores de saída nas estratégias da unidade.");
        }
        return switch (etapa) {
            case "separacao" -> EtapaSaida.SEPARACAO;
            case "expedicao" -> EtapaSaida.EXPEDICAO;
            default -> throw new EntityNotFoundException("Etapa do coletor não encontrada.");
        };
    }

    @jakarta.inject.Inject
    mini.system.wms.security.ArmazemAutenticado autenticado;

    public record Falta(@jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Size(max = 160) String motivo) {}
    public record Decisao(@NotNull ColetorSaidaService.Decisao acao) {}

    @POST
    @Path("/separacao/{id}/divergencia")
    public ColetorSaidaResponse apontar(@PathParam("id") Long id, @NotNull @Valid Falta falta) {
        etapaAtiva("separacao");
        return coletor.apontarDivergencia(id, falta.motivo(), autenticado.exigirUsuario().login);
    }

    @POST
    @Path("/separacao/{id}/divergencia/decidir")
    public void decidir(@PathParam("id") Long id, @NotNull @Valid Decisao decisao) {
        etapaAtiva("separacao");
        var usuario = autenticado.exigirUsuario();
        if (usuario.perfil != mini.system.wms.entity.enums.PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("A divergência exige decisão de um supervisor da unidade.");
        }
        coletor.decidirDivergencia(id, decisao.acao(), usuario.login);
    }
}
