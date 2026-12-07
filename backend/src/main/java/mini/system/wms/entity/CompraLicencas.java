package mini.system.wms.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "compra_licencas")
public class CompraLicencas {
    @Id
    public UUID id;
    @Column(name = "armazem_id")
    public Long armazemId;
    public String unidade;
    public String solicitante;
    public int quantidade;
    @Column(name = "preco_unitario")
    public BigDecimal precoUnitario;
    @Column(name = "criado_em")
    public Instant criadoEm;
    public String estado;
    @Column(name = "pagamento_id")
    public String pagamentoId;
    @Column(name = "link_pagamento")
    public String linkPagamento;
    @Column(name = "vagas_aplicadas")
    public boolean vagasAplicadas;

    public BigDecimal total() {
        return precoUnitario.multiply(BigDecimal.valueOf(quantidade));
    }
}
