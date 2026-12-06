package mini.system.wms.entity;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "volume_checkout")
public class VolumeCheckout {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pedido_id", nullable = false)
    public Pedido pedido;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "caixa_fechada", nullable = false)
    public boolean caixaFechada;

    @Column(name = "lido_em")
    public LocalDateTime lidoEm;

    @Column(name = "lido_por", length = 255)
    public String lidoPor;

    @ElementCollection
    @CollectionTable(name = "volume_checkout_item", joinColumns = @JoinColumn(name = "volume_id"))
    @MapKeyColumn(name = "produto_id")
    @Column(name = "quantidade", nullable = false)
    public Map<Long, Integer> itens = new LinkedHashMap<>();

    public String codigo() {
        return codigo(id);
    }

    public static String codigo(long id) {
        return String.format(java.util.Locale.ROOT, "V%08d", id);
    }
}
