package mini.system.wms.repository;

import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.Produto;

/**
 * Repositório de produtos.
 */
@ApplicationScoped
public class ProdutoRepository implements PanacheRepository<Produto> {

    /**
     * Busca um produto pelo código/SKU (único).
     */
    public Optional<Produto> findByCodigo(String codigo) {
        return find("codigo", codigo).firstResultOptional();
    }

    /**
     * Carrega o produto adquirindo um lock pessimista de escrita
     * (PESSIMISTIC_WRITE) na linha, para serializar as mutações de saldo.
     * Retorna {@code null} quando o produto não existe.
     */
    public Produto findByIdForUpdate(Long id) {
        return getEntityManager().find(Produto.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    public void recarregarTravado(Produto produto) {
        var saldos = getEntityManager().createQuery("""
                select saldoFisico, saldoReservado, custoMedioUnitario from Produto where id = :id
                """, Object[].class).setParameter("id", produto.id).getSingleResult();
        produto.saldoFisico = (Integer) saldos[0];
        produto.saldoReservado = (Integer) saldos[1];
        produto.custoMedioUnitario = (java.math.BigDecimal) saldos[2];
    }

    /**
     * Lista os produtos ativos cujo saldo disponível
     * ({@code saldoFisico - saldoReservado}) está no limite ou abaixo do
     * estoque mínimo.
     */
    public List<Produto> findLowStock() {
        return list("ativo = true and (saldoFisico - saldoReservado) <= estoqueMinimo");
    }
}
