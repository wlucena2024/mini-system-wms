package mini.system.wms.resource;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.movimentacao.MovimentacaoResponse;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;
import mini.system.wms.repository.MovimentacaoEstoqueRepository;

/**
 * Endpoint somente-leitura do livro-razão de estoque (log de movimentação). A
 * consulta é read-only e sem regra de negócio, então injeta o repository
 * diretamente. Os filtros são todos opcionais; o resultado é ordenado por
 * {@code dataHora} desc.
 */
@Transactional
@OperacaoArmazem
@Path("/api/movimentacoes")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Movimentações")
public class MovimentacaoResource {

    private final MovimentacaoEstoqueRepository repository;

    public MovimentacaoResource(MovimentacaoEstoqueRepository repository) {
        this.repository = repository;
    }

    @GET
    @Operation(summary = "Lista movimentações do ledger com filtros opcionais, ordenadas por dataHora desc")
    public List<MovimentacaoResponse> listar(
            @QueryParam("tipo") TipoMovimentacao tipo,
            @QueryParam("produtoId") Long produtoId,
            @QueryParam("transacaoId") UUID transacaoId,
            @QueryParam("inicio") LocalDate inicio,
            @QueryParam("fim") LocalDate fim,
            @QueryParam("origemTipo") OrigemDocumento origemTipo,
            @QueryParam("documento") String documento,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 100) {
            throw new mini.system.wms.exception.BusinessException("Página inválida.");
        }
        return repository.buscar(tipo, produtoId, transacaoId, inicio, fim, origemTipo, documento, pagina).stream()
                .map(MovimentacaoResponse::from)
                .toList();
    }

    @GET
    @Path("/{transacaoId}")
    @Operation(summary = "Lista todas as movimentações de uma transação")
    public List<MovimentacaoResponse> listarPorTransacao(@PathParam("transacaoId") UUID transacaoId) {
        return repository.listarPorTransacao(transacaoId).stream()
                .map(MovimentacaoResponse::from)
                .toList();
    }
}
