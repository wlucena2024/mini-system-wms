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

import mini.system.wms.entity.enums.PerfilUsuario;

/**
 * Usuario do sistema. Todo usuario (exceto o MASTER) pertence a um armazem/loja.
 * A senha e guardada apenas como hash bcrypt.
 */
@Entity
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
