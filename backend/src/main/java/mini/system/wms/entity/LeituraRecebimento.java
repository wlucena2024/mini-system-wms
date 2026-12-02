package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "leitura_recebimento")
public class LeituraRecebimento {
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

    @Column(name = "lido_em")
    public java.time.LocalDateTime lidoEm;

    @Column(name = "codigo_lote", length = 60)
    public String codigoLote;
}
