package mini.system.wms.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Alerta de estoque baixo, registrado quando uma movimentação RESERVA/SAIDA
 * cruza o limite do estoque mínimo do produto.
 */
@Entity
@Table(name = "alerta_estoque")
public class AlertaEstoque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @Column(nullable = false)
    public int saldoNoMomento;

    @Column(nullable = false)
    public int estoqueMinimo;

    @Column(nullable = false)
    public LocalDateTime dataHora;

    @Column(nullable = false)
    public boolean lido = false;
}
