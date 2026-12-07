package mini.system.wms.entity;

import java.math.BigDecimal;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "configuracao_licencas")
public class ConfiguracaoLicencas {
    @Id
    public Integer id;
    public BigDecimal preco;
}
