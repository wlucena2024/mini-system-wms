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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;

/**
 * Armazem ou loja cadastrado pelo administrador geral. Para CPF, {@code nome} e
 * o nome completo; para CNPJ, e a razao social (e os campos fiscais sao opcionais).
 */
@Entity
@Table(name = "armazem")
public class Armazem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, length = 63, updatable = false)
    public String slug;

    @Column(nullable = false, updatable = false)
    public boolean demonstracao;

    @Column(name = "limite_licencas", nullable = false)
    public int limiteLicencas = 1;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public TipoArmazem tipo;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_documento", nullable = false, length = 10)
    public TipoDocumento tipoDocumento;

    /** Somente digitos (11 para CPF, 14 para CNPJ). */
    @Column(nullable = false, unique = true, length = 14)
    public String documento;

    @Column(nullable = false, length = 200)
    public String nome;

    @Column(name = "nome_fantasia", length = 200)
    public String nomeFantasia;

    @Column(name = "inscricao_estadual", length = 30)
    public String inscricaoEstadual;

    @Column(name = "inscricao_municipal", length = 30)
    public String inscricaoMunicipal;

    @Column(name = "regime_tributario", length = 40)
    public String regimeTributario;

    @Column(length = 20)
    public String cnae;

    @Column(nullable = false, length = 8)
    public String cep;

    @Column(nullable = false, length = 200)
    public String logradouro;

    @Column(nullable = false, length = 20)
    public String numero;

    @Column(length = 100)
    public String complemento;

    @Column(nullable = false, length = 100)
    public String bairro;

    @Column(nullable = false, length = 100)
    public String cidade;

    @Column(nullable = false, length = 2)
    public String uf;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public StatusArmazem status = StatusArmazem.ATIVO;

    /** Motivo da suspensao/inativacao (ex.: falta de pagamento da licenca). */
    @Column(name = "motivo_status", length = 255)
    public String motivoStatus;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "atualizado_em")
    public LocalDateTime atualizadoEm;

    @PrePersist
    void definirSlugInterno() {
        if (slug == null) slug = "unidade-" + UUID.randomUUID();
    }
}
