package mini.system.wms.entity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * Produto / SKU. Os saldos ({@code saldoFisico}, {@code saldoReservado}) são
 * denormalizados e mantidos exclusivamente pelas movimentações de estoque; não
 * são editáveis pelo CRUD. {@code saldoDisponivel} NÃO é persistido — é
 * calculado ({@code saldoFisico - saldoReservado}) no mapper do DTO.
 * Exclusão é lógica via {@code ativo}.
 */
@Entity
@Table(name = "produto")
public class Produto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String codigo;

    @Column(nullable = false)
    public String nome;

    @Column
    public String descricao;

    @ManyToOne(optional = false)
    @JoinColumn(name = "unidade_medida_id", nullable = false)
    public UnidadeMedida unidadeMedida;

    @Column(nullable = false)
    public int estoqueMinimo;

    @Column(nullable = false)
    public int saldoFisico = 0;

    @Column(nullable = false)
    public int saldoReservado = 0;

    /**
     * Preço de venda cadastrado, copiado para o item do pedido ao criá-lo.
     */
    @Column(name = "valor_unitario", nullable = false, precision = 14, scale = 2)
    public BigDecimal precoVenda = BigDecimal.ZERO;

    @Column(name = "custo_medio_unitario", precision = 22, scale = 8)
    public BigDecimal custoMedioUnitario;

    @Column(nullable = false)
    public boolean ativo = true;

    @Column(name = "controla_lote", nullable = false)
    public boolean controlaLote;

    @OneToMany(mappedBy = "produto", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @org.hibernate.annotations.BatchSize(size = 50)
    public List<ProdutoEmbalagem> embalagens = new ArrayList<>();

    public String ean13Base() {
        return embalagens.stream()
                .filter(embalagem -> embalagem.unidadeMedida.id.equals(unidadeMedida.id))
                .map(embalagem -> embalagem.ean13)
                .findFirst().orElse(null);
    }
}
