package mini.system.wms.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "saque_licencas")
public class SaqueLicencas {
    @Id
    public UUID id;
    public String administrador;
    public String destino;
    public BigDecimal valor;
    @Column(name = "criado_em")
    public Instant criadoEm;
    public String estado;
    @Column(name = "transferencia_id")
    public String transferenciaId;
}
