package mini.system.wms.entity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import mini.system.wms.entity.enums.StatusRecebimento;

/**
 * Recebimento (entrada) de mercadoria, com seus itens. Ao confirmar, gera
 * movimentações ENTRADA e eleva o saldo físico dos produtos.
 */
@Entity
@Table(name = "recebimento")
public class Recebimento {

    @Column(name = "conferencia_obrigatoria")
    public Boolean conferenciaObrigatoria;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String fornecedor;

    @Column(name = "fornecedor_id")
    public Long fornecedorId;

    @Column(name = "previsao_id")
    public Long previsaoId;

    @Column(name = "nota_fiscal", length = 60)
    public String notaFiscal;

    @Column(name = "motivo_divergencia", length = 160)
    public String motivoDivergencia;

    @Column(name = "divergencia_aprovada_por", length = 120)
    public String divergenciaAprovadaPor;

    @Column(nullable = false)
    public LocalDate data;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public StatusRecebimento status;

    @Column(name = "confirmado_em")
    public java.time.LocalDateTime confirmadoEm;

    @Column(name = "confirmado_por_id")
    public Long confirmadoPorId;

    @OneToMany(mappedBy = "recebimento", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<RecebimentoItem> itens = new ArrayList<>();

    @OneToMany(mappedBy = "recebimento", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    public List<LeituraRecebimento> leituras = new ArrayList<>();
}
