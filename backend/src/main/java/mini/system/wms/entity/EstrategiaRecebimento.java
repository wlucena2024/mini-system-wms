package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Estratégia da área RECEBIMENTO (singleton, id fixo = 1). Define se os
 * recebimentos são confirmados automaticamente na criação.
 */
@Entity
@Table(name = "estrategia_recebimento")
public class EstrategiaRecebimento {

    @Id
    public Long id;

    @Column(nullable = false)
    public boolean autoConfirmar = false;

    @Column(name = "coletor_ativo", nullable = false, columnDefinition = "boolean default false")
    public boolean coletorAtivo;
}
