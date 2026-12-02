package mini.system.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import mini.system.wms.entity.enums.ModoBaixa;

/**
 * Estratégia da área PEDIDO (singleton, id fixo = 1). Define o modo de baixa e
 * os parâmetros de numeração automática por tipo de pedido.
 */
@Entity
@Table(name = "estrategia_pedido")
public class EstrategiaPedido {

    @Id
    public Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public ModoBaixa modoBaixa = ModoBaixa.RESERVA;

    @Column(nullable = false)
    public String prefixoFisico = "LJ";

    @Column(nullable = false)
    public String prefixoVirtual = "PV";

    @Column(nullable = false)
    public int numeroInicialFisico = 1000;

    @Column(nullable = false)
    public int numeroInicialVirtual = 1000;

    @Column(nullable = false)
    public int incremento = 1;

    @Column(nullable = false)
    public boolean numeracaoAutomaticaAtiva = true;

    @Column(name = "dias_semana_dashboard", nullable = false)
    public int diasSemanaDashboard = 7;

    @Column(name = "prazo_expedicao_dashboard", nullable = false)
    public int prazoExpedicaoDashboard = 2;
}
