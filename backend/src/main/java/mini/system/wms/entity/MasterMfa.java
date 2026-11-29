package mini.system.wms.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "master_mfa")
public class MasterMfa {
    @Id
    @Column(name = "usuario_id")
    public Long usuarioId;
    @Column(name = "segredo_cifrado", nullable = false, length = 120)
    public String segredoCifrado;
    @Column(name = "ultimo_passo")
    public Long ultimoPasso;
    @Column(name = "recuperacao_hashes", length = 600)
    public String recuperacaoHashes;
    @Column(nullable = false, columnDefinition = "integer default 0")
    public int falhas;
    @Column(name = "tentar_apos")
    public Instant tentarApos;
}
