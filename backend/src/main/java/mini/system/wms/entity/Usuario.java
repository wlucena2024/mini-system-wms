package mini.system.wms.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

import mini.system.wms.entity.enums.PerfilUsuario;

/**
 * Usuario do sistema. Todo usuario (exceto o MASTER) pertence a um armazem/loja.
 * A senha e guardada apenas como hash bcrypt.
 */
@Entity
@DynamicUpdate
@Table(name = "usuario")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /** Nulo apenas para o administrador geral (MASTER). */
    @ManyToOne
    @JoinColumn(name = "armazem_id")
    public Armazem armazem;

    @Column(nullable = false, length = 150)
    public String nome;

    /** Login em minusculas, unico em todo o sistema. */
    @Column(nullable = false, unique = true, length = 60)
    public String login;

    @Column(name = "senha_hash", nullable = false, length = 100)
    public String senhaHash;

    @Column(name = "versao_credencial", nullable = false, columnDefinition = "bigint default 0")
    public long versaoCredencial;

    @Column(name = "troca_senha_obrigatoria", nullable = false, columnDefinition = "boolean default false")
    public boolean trocaSenhaObrigatoria;

    @Column(name = "gerencia_usuarios", nullable = false, columnDefinition = "boolean default false")
    public boolean gerenciaUsuarios;

    @Column(name = "permissoes_telas")
    public Long permissoesTelas;

    @Column(name = "funcao_separador", nullable = false)
    public boolean funcaoSeparador;

    @Column(name = "funcao_conferente", nullable = false)
    public boolean funcaoConferente;

    @Column(name = "motivo_suspensao", length = 255)
    public String motivoSuspensao;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public PerfilUsuario perfil;

    @Column(nullable = false)
    public boolean ativo = true;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "ultimo_login_em")
    public LocalDateTime ultimoLoginEm;
}
