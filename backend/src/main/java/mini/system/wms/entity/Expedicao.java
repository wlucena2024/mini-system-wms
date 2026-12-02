package mini.system.wms.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import mini.system.wms.entity.enums.StatusExpedicao;

/**
 * Expedição vinculada a um pedido. O FK {@code pedido_id} é {@code unique},
 * garantindo no schema no máximo uma expedição por pedido (NIT-1).
 */
@Entity
@Table(name = "expedicao")
public class Expedicao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "pedido_id", unique = true, nullable = false)
    public Pedido pedido;

    @Column(nullable = false)
    public LocalDate data;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public StatusExpedicao status;

    @Column
    public String transportadora;

    @Column(name = "transportadora_id")
    public Long transportadoraId;

    @Column
    public String observacao;

    @Column(name = "nfe_numero", length = 9)
    public String nfeNumero;

    @Column(name = "nfe_serie", length = 3)
    public String nfeSerie;

    @Column(name = "nfe_chave", length = 44)
    public String nfeChave;

    @Column(name = "faturado_em")
    public java.time.Instant faturadoEm;

    @Column(name = "expedido_em")
    public java.time.LocalDateTime expedidoEm;

    @Column(name = "expedido_por_id")
    public Long expedidoPorId;
}
