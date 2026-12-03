package mini.system.wms.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;

@Entity
@Table(name = "inventario")
public class Inventario {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "armazem_id", nullable = false)
    public Long armazemId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    public Produto produto;

    @Column(nullable = false)
    public int saldoAnterior;

    @Column(name = "endereco_id")
    public Long enderecoId;

    @Column(name = "ciclo_id")
    public Long cicloId;
    @Column(name = "saldo_lote_id")
    public Long saldoLoteId;

    @Column(name = "codigo_lote", length = 60)
    public String codigoLote;

    @Column(name = "ultima_movimentacao_lote_id")
    public Long ultimaMovimentacaoLoteId;

    @Column(name = "ultima_movimentacao_endereco_id")
    public Long ultimaMovimentacaoEnderecoId;
    @Column(nullable = false)
    public int quantidadeContada;
    @Column(nullable = false, length = 160)
    public String motivo;
    @Column(nullable = false, length = 120)
    public String contadoPor;
    @Column(nullable = false)
    public LocalDateTime contadoEm;
    @Column(length = 120)
    public String aprovadoPor;
    public LocalDateTime aprovadoEm;
    public LocalDateTime canceladoEm;
}
