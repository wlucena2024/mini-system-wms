package mini.system.wms.resource;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.SolicitacaoDevolucaoService;
import mini.system.wms.service.SolicitacaoDevolucaoService.*;

@OperacaoArmazem
@Transactional
@Path("/api/retornos/solicitacoes")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class SolicitacaoDevolucaoResource {
    public record Decisao(@NotNull Boolean aprovada) {}
    private final EntityManager em;
    private final SolicitacaoDevolucaoService service;
    private final RetornoEstoqueResource retornos;
    private final ArmazemAutenticado autenticado;

    public SolicitacaoDevolucaoResource(EntityManager em, SolicitacaoDevolucaoService service,
            RetornoEstoqueResource retornos, ArmazemAutenticado autenticado) {
        this.em = em;
        this.service = service;
        this.retornos = retornos;
        this.autenticado = autenticado;
    }

    @GET
    public List<Solicitacao> listar(@QueryParam("estado") Estado estado, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return service.listar(autenticado.exigirUsuario().armazem.id, estado, pagina);
    }

    @GET @Path("/{id}")
    public Detalhe consultar(@PathParam("id") long id) { return service.detalhe(autenticado.exigirUsuario().armazem.id, id, false); }

    @PUT @Path("/{id}/decisao")
    public void decidir(@PathParam("id") long id, @Valid @NotNull Decisao dados) {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("Somente o supervisor titular pode analisar devoluções.");
        var ator = autenticado.exigirUsuario();
        service.decidir(ator.armazem.id, id, ator.login, dados.aprovada());
    }

    @PUT @Path("/{id}/recebimento")
    public void receber(@PathParam("id") long id, @NotNull @Valid Recebimento dados) {
        var ator = autenticado.exigirUsuario();
        var detalhe = service.detalhe(ator.armazem.id, id, true);
        var solicitacao = detalhe.solicitacao();
        if (solicitacao.estado() == Estado.RECEBIDA) return;
        if (solicitacao.estado() != Estado.APROVADA) throw new ConflictException("A solicitação precisa ser aprovada primeiro.");
        Map<Long, Long> previstas = new TreeMap<>();
        for (Item item : detalhe.itens()) previstas.put(item.produtoId(), (long) item.quantidade());
        Map<Long, Long> recebidas = new TreeMap<>();
        for (ItemRecebido item : dados.itens()) recebidas.merge(item.produtoId(), (long) item.quantidade(), Long::sum);
        if (!Objects.equals(previstas, recebidas)) {
            throw new BusinessException("As quantidades recebidas devem corresponder às aprovadas.");
        }
        var itens = dados.itens().stream().sorted(Comparator.comparing(ItemRecebido::produtoId)).toList();
        for (ItemRecebido item : itens) {
            var retorno = (Number) retornos.registrar(new RetornoEstoqueResource.Entrada(solicitacao.pedidoId(), item.produtoId(),
                    item.quantidade(), solicitacao.motivo(), item.saldoLoteId()), null);
            em.createNativeQuery("""
                    update retorno_estoque set solicitacao_id = :solicitacao where armazem_id = :unidade and id = :id
                    """).setParameter("unidade", ator.armazem.id).setParameter("id", retorno.longValue())
                    .setParameter("solicitacao", id).executeUpdate();
        }
        service.concluirRecebimento(ator.armazem.id, id, ator.login);
    }
}
