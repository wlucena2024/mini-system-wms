package mini.system.wms.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Item de um pedido: produto, quantidade e valor unitário (snapshot).
 */
@Entity
@Table(name = "pedido_item")
public class PedidoItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pedido_id", nullable = false)
    public Pedido pedido;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @Column(nullable = false)
    public int quantidade;

    @Column(name = "quantidade_solicitada")
    public Integer quantidadeSolicitada;

    /**
     * Valor unitário (R$) fotografado (snapshot) do produto no momento da
     * criação do pedido; mudanças posteriores de preço não alteram pedidos antigos.
     */
    @Column(name = "valor_unitario", nullable = false, precision = 14, scale = 2)
    public BigDecimal valorUnitario = BigDecimal.ZERO;
}
