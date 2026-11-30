package mini.system.wms.security;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.repository.UsuarioRepository;

/**
 * Cria o administrador geral (MASTER) no primeiro start, se ainda não existir.
 * A senha vem de WMS_MASTER_PASSWORD; sem ela, gera uma senha aleatória e a
 * exibe UMA vez no log. Nunca há senha fixa no código.
 */
@ApplicationScoped
public class MasterBootstrap {

    private static final Logger LOG = Logger.getLogger(MasterBootstrap.class);
    private static final String ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private final UsuarioRepository usuarioRepository;
    private final SenhaService senhaService;
    private final String login;
    private final Optional<String> senhaConfigurada;

    public MasterBootstrap(
            UsuarioRepository usuarioRepository,
            SenhaService senhaService,
            @ConfigProperty(name = "wms.master.login", defaultValue = "master") String login,
            @ConfigProperty(name = "wms.master.password") Optional<String> senhaConfigurada) {
        this.usuarioRepository = usuarioRepository;
        this.senhaService = senhaService;
        this.login = login.trim().toLowerCase(Locale.ROOT);
        this.senhaConfigurada = senhaConfigurada;
    }

    void aoIniciar(@Observes StartupEvent evento) {
        QuarkusTransaction.requiringNew().run(() -> {
            if (usuarioRepository.existeMaster()) {
                return;
            }
            boolean gerada = senhaConfigurada.filter(s -> s.length() >= 8).isEmpty();
            if (gerada && io.quarkus.runtime.LaunchMode.current() == io.quarkus.runtime.LaunchMode.NORMAL) {
                throw new IllegalStateException("Defina WMS_MASTER_PASSWORD no primeiro start do ambiente.");
            }
            String senha = gerada ? gerarSenha() : senhaConfigurada.get();

            Usuario master = new Usuario();
            master.armazem = null;
            master.nome = "Administrador geral";
            master.login = login;
            master.senhaHash = senhaService.gerarHash(senha);
            master.perfil = PerfilUsuario.MASTER;
            master.ativo = true;
            master.criadoEm = LocalDateTime.now();
            usuarioRepository.persist(master);

            if (gerada) {
                LOG.warnf("Administrador geral criado. Login: %s | Senha: %s  (anote agora: não será exibida de novo."
                        + " Para definir a sua, use WMS_MASTER_PASSWORD antes do primeiro start.)", login, senha);
            } else {
                LOG.infof("Administrador geral criado com o login '%s' e a senha de WMS_MASTER_PASSWORD.", login);
            }
        });
    }

    private static String gerarSenha() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(ALFABETO.charAt(random.nextInt(ALFABETO.length())));
        }
        return sb.toString();
    }
}
