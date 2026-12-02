package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import mini.system.wms.entity.enums.EtapaSaida;

@Entity
@Table(name = "leitura_saida")
public class LeituraSaida {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pedido_id", nullable = false)
    public Pedido pedido;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public EtapaSaida etapa;

    @Column(nullable = false)
    public int quantidade;

    @Column(name = "lido_em")
    public java.time.LocalDateTime lidoEm;

    @Column(name = "endereco_id")
    public Long enderecoId;

    @Column(name = "saldo_lote_id")
    public Long saldoLoteId;
}
