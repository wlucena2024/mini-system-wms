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
 * Item de um recebimento: produto, quantidade recebida e valor unitário da nota.
 */
@Entity
@Table(name = "recebimento_item")
public class RecebimentoItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "recebimento_id", nullable = false)
    public Recebimento recebimento;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @Column(nullable = false)
    public int quantidade;

    @Column(name = "quantidade_recebida")
    public Integer quantidadeRecebida;

    public int quantidadeEfetiva() {
        return quantidadeRecebida == null ? quantidade : quantidadeRecebida;
    }

    @Column(name = "quantidade_conferida", nullable = false, columnDefinition = "integer default 0")
    public int quantidadeConferida;

    /** Valor unitário (R$) do item conforme a nota fiscal. */
    @Column(name = "valor_unitario", precision = 18, scale = 6)
    public BigDecimal custoUnitario;

    @Column(name = "codigo_lote", length = 60)
    public String codigoLote;

    public java.time.LocalDate validade;
}
