package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Estratégia da área EXPEDICAO (singleton, id fixo = 1). Não há flag de modo de
 * estoque: a primeira expedição segue o {@code modoBaixa}
 * fotografado no pedido.
 */
@Entity
@Table(name = "estrategia_expedicao")
public class EstrategiaExpedicao {

    @Id
    public Long id;

    @Column
    public String observacoes;

    @Column(name = "coletores_ativos", nullable = false, columnDefinition = "boolean default false")
    public boolean coletoresAtivos;

    @Column(name = "checkout_ativo", nullable = false, columnDefinition = "boolean default false")
    public boolean checkoutAtivo;
}
