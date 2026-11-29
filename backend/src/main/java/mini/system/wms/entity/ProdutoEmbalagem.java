package mini.system.wms.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "produto_embalagem")
public class ProdutoEmbalagem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @ManyToOne(optional = false)
    @JoinColumn(name = "unidade_medida_id", nullable = false)
    public UnidadeMedida unidadeMedida;

    @Column(nullable = false, length = 32)
    public String ean13;

    @Column(name = "codigo_interno", nullable = false, columnDefinition = "boolean default false")
    public boolean codigoInterno;

    @Column(name = "fator_conversao", nullable = false)
    public int fatorConversao = 1;

    @Column(name = "unidade_componente_id")
    public Long unidadeComponenteId;

    public Integer lastro;
    public Integer camadas;

    @Column(name = "altura_cm", precision = 8, scale = 2)
    public BigDecimal alturaCm;
}
