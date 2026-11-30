package mini.system.wms.entity;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;

/**
 * Livro-razão (ledger) de estoque — append-only. Cada movimentação referencia
 * o produto, o tipo, a quantidade e o documento de origem para rastreabilidade.
 */
@Entity
@Table(name = "movimentacao_estoque", indexes = @Index(name = "idx_mov_transacao", columnList = "transacao_id"))
public class MovimentacaoEstoque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /**
     * Identificador da transação de negócio que agrupa todas as movimentações
     * geradas por UMA mesma operação (ex.: as 3 ENTRADAs da confirmação de um
     * recebimento compartilham este id). Cancelamentos recebem um novo id.
     */
    @Column(name = "transacao_id", nullable = false, columnDefinition = "uuid")
    public UUID transacaoId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public TipoMovimentacao tipo;

    @Column(nullable = false)
    public int quantidade;

    @Column(name = "custo_unitario", precision = 22, scale = 8)
    public java.math.BigDecimal custoUnitario;

    @Column(nullable = false)
    public LocalDateTime dataHora;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public OrigemDocumento origemTipo;

    @Column
    public Long origemId;

    @Column
    public String origemNumero;

    @Column(columnDefinition = "text")
    public String observacao;
}
