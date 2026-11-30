package mini.system.wms.repository;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.Recebimento;

/**
 * Repositório de recebimentos.
 */
@ApplicationScoped
public class RecebimentoRepository implements PanacheRepository<Recebimento> {

    /**
     * Soma (quantidade x valor unitário) dos itens de recebimentos CONFIRMADOS no
     * período [inicio, fim]. Recebimentos RASCUNHO e CANCELADO são excluídos.
     */
    public BigDecimal somarValorConfirmado(LocalDate inicio, LocalDate fim) {
        Object resultado = getEntityManager()
                .createQuery(
                        "select sum(round(coalesce(i.quantidadeRecebida, i.quantidade) * i.custoUnitario, 2)) "
                                + "from Recebimento r join r.itens i "
                                + "where r.status = mini.system.wms.entity.enums.StatusRecebimento.CONFIRMADO "
                                + "and r.data between :inicio and :fim",
                        Object.class)
                .setParameter("inicio", inicio)
                .setParameter("fim", fim)
                .getSingleResult();
        return resultado == null ? BigDecimal.ZERO : new BigDecimal(resultado.toString());
    }
}
