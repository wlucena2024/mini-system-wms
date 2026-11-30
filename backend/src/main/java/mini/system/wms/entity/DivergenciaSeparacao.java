package mini.system.wms.entity;

import java.time.LocalDateTime;
import jakarta.persistence.*;

@Entity
@Table(name = "divergencia_separacao")
public class DivergenciaSeparacao {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pedido_id", nullable = false)
    public Pedido pedido;

    @Column(nullable = false, length = 160)
    public String motivo;
    @Column(nullable = false, length = 120)
    public String operador;
    @Column(name = "registrada_em", nullable = false)
    public LocalDateTime registradaEm;
    @Column(length = 120)
    public String supervisor;
    @Column(length = 12)
    public String decisao;
    @Column(name = "decidida_em")
    public LocalDateTime decididaEm;
}
