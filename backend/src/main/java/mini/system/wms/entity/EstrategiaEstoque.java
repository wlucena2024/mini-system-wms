package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Estratégia da área ESTOQUE (singleton, id fixo = 1). Define o estoque mínimo
 * padrão e se o alerta de estoque baixo está ativo.
 */
@Entity
@Table(name = "estrategia_estoque")
public class EstrategiaEstoque {

    @Id
    public Long id;

    @Column(nullable = false)
    public int estoqueMinimoPadrao = 1;

    @Column(nullable = false)
    public boolean alertaBaixoEstoqueAtivo = true;
}
