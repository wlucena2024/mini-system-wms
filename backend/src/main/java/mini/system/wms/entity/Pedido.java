package mini.system.wms.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
import jakarta.persistence.Table;

import mini.system.wms.entity.enums.ModoBaixa;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.entity.enums.TipoPedido;

/**
 * Pedido físico (loja) ou virtual (plataforma). O {@code modoBaixa} é
 * fotografado (snapshot) da estratégia na criação, de modo que mudanças
 * posteriores de estratégia não corrompam pedidos em andamento.
 */
@Entity
@Table(name = "pedido")
public class Pedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String numero;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public TipoPedido tipo;

    @Column
    public String plataforma;

    @Column
    public String numeroExterno;

    @Column
    public String cliente;

    @Column(name = "cliente_id")
    public Long clienteId;

    @Column(nullable = false)
    public LocalDate data;

    @Column(name = "criado_em")
    public LocalDateTime criadoEm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public StatusPedido status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public ModoBaixa modoBaixa;

    @Enumerated(EnumType.STRING)
    @Column(name = "fluxo_saida")
    public mini.system.wms.entity.enums.FluxoSaida fluxoSaida;

    @Enumerated(EnumType.STRING)
    @Column(name = "canal_operacional")
    public mini.system.wms.entity.enums.CanalPedido canalOperacional;

    @Column(name = "separado_em")
    public LocalDateTime separadoEm;

    @Column(name = "separado_por_id")
    public Long separadoPorId;

    @Column(name = "checkout_em")
    public LocalDateTime checkoutEm;

    @Column(name = "checkout_por_id")
    public Long checkoutPorId;

    @Column(name = "confirmado_integracao_em")
    public java.time.Instant confirmadoIntegracaoEm;

    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true)
    @org.hibernate.annotations.BatchSize(size = 50)
    public List<PedidoItem> itens = new ArrayList<>();
}
