package mini.system.wms.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "auditoria_admin", indexes = @Index(name = "idx_auditoria_admin_unidade", columnList = "armazem_id,id"))
public class AuditoriaAdmin {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "ocorrido_em", nullable = false)
    public Instant ocorridoEm;
    @Column(name = "administrador_id", nullable = false)
    public Long administradorId;
    @Column(name = "administrador_nome", nullable = false, length = 150)
    public String administradorNome;
    @Column(name = "administrador_login", nullable = false, length = 60)
    public String administradorLogin;
    @Column(nullable = false, length = 40)
    public String acao;
    @Column(name = "armazem_id", nullable = false)
    public Long armazemId;
    @Column(name = "armazem_nome", nullable = false, length = 200)
    public String armazemNome;
    @Column(name = "usuario_login", length = 60)
    public String usuarioLogin;
}
