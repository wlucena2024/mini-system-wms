package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Unidade de medida (ex.: UN, KG, CX, L). Exclusão é lógica via {@code ativo}.
 */
@Entity
@Table(name = "unidade_medida")
public class UnidadeMedida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(unique = true, nullable = false, length = 10)
    public String sigla;

    @Column(nullable = true)
    public String descricao;

    @Column(nullable = false)
    public boolean ativo = true;
}
