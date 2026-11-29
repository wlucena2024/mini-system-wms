package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Estratégia da área EXPEDICAO (singleton, id fixo = 1). Não há flag de modo de
 * estoque nesta fase (MEDIUM-2): a expedição sempre segue o {@code modoBaixa}
 * fotografado no pedido. O único campo é {@code observacoes}, reservado para
 * parâmetros futuros, mantendo a superfície GET/PUT das quatro áreas uniforme.
 */
@Entity
@Table(name = "estrategia_expedicao")
public class EstrategiaExpedicao {

    @Id
    public Long id;

    @Column
    public String observacoes;
}
