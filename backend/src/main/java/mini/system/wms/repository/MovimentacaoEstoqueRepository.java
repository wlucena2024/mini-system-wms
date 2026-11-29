package mini.system.wms.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Sort;
import mini.system.wms.entity.MovimentacaoEstoque;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;

/**
 * Repositório do livro-razão de estoque (append-only).
 */
@ApplicationScoped
public class MovimentacaoEstoqueRepository implements PanacheRepository<MovimentacaoEstoque> {

    /**
     * Consulta o ledger com filtros opcionais (nulos são ignorados), ordenando
     * por {@code dataHora} desc. {@code inicio}/{@code fim} são comparados contra
     * a parte de data: inclui o dia inteiro de {@code fim}.
     */
    public List<MovimentacaoEstoque> buscar(TipoMovimentacao tipo, Long produtoId, UUID transacaoId,
            LocalDate inicio, LocalDate fim, OrigemDocumento origemTipo) {
        StringBuilder query = new StringBuilder("1 = 1");
        List<Object> params = new ArrayList<>();
        if (tipo != null) {
            query.append(" and tipo = ?").append(params.size() + 1);
            params.add(tipo);
        }
        if (produtoId != null) {
            query.append(" and produto.id = ?").append(params.size() + 1);
            params.add(produtoId);
        }
        if (transacaoId != null) {
            query.append(" and transacaoId = ?").append(params.size() + 1);
            params.add(transacaoId);
        }
        if (origemTipo != null) {
            query.append(" and origemTipo = ?").append(params.size() + 1);
            params.add(origemTipo);
        }
        if (inicio != null) {
            query.append(" and dataHora >= ?").append(params.size() + 1);
            params.add(inicio.atStartOfDay());
        }
        if (fim != null) {
            query.append(" and dataHora < ?").append(params.size() + 1);
            params.add(fim.plusDays(1).atStartOfDay());
        }
        return find(query + " order by dataHora desc", params.toArray()).list();
    }

    /**
     * Lista todas as movimentações de uma transação de negócio, ordenadas por
     * {@code dataHora} desc.
     */
    public List<MovimentacaoEstoque> listarPorTransacao(UUID transacaoId) {
        return find("transacaoId = ?1", Sort.by("dataHora", Sort.Direction.Descending), transacaoId).list();
    }
}
