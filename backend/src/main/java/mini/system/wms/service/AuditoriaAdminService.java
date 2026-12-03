package mini.system.wms.service;

import java.time.Instant;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

import mini.system.wms.entity.AuditoriaAdmin;
import mini.system.wms.entity.Usuario;
import mini.system.wms.security.AdministradorAutenticado;

@ApplicationScoped
public class AuditoriaAdminService {
    public enum Acao {
        UNIDADE_CRIADA, UNIDADE_EDITADA, UNIDADE_SUSPENSA, UNIDADE_INATIVADA, UNIDADE_REATIVADA, UNIDADE_EXCLUIDA,
        SENHA_SUPERVISOR_REDEFINIDA, OPERADOR_CRIADO, OPERADOR_EDITADO, OPERADOR_BLOQUEADO, OPERADOR_ATIVADO,
        OPERADOR_SUSPENSO, DELEGACAO_ALTERADA, PERMISSOES_TELAS_ALTERADAS, SENHA_OPERADOR_REDEFINIDA,
        FUNCOES_OPERACIONAIS_ALTERADAS
    }

    public record Evento(Long id, Instant ocorridoEm, String administradorNome, String administradorLogin,
            String acao, Long armazemId, String armazemNome, String usuarioLogin) {
        static Evento from(AuditoriaAdmin registro) {
            return new Evento(registro.id, registro.ocorridoEm, registro.administradorNome, registro.administradorLogin,
                    registro.acao, registro.armazemId, registro.armazemNome, registro.usuarioLogin);
        }
    }

    public record Pagina(List<Evento> eventos, boolean temProxima) {}

    private static final int TAMANHO_PAGINA = 25;
    private final EntityManager em;
    private final AdministradorAutenticado administrador;

    public AuditoriaAdminService(EntityManager em, AdministradorAutenticado administrador) {
        this.em = em;
        this.administrador = administrador;
    }

    public void registrar(Acao acao, Long unidadeId, String unidadeNome, String usuarioLogin) {
        registrar(administrador.exigir(), acao, unidadeId, unidadeNome, usuarioLogin);
    }

    void registrar(Usuario ator, Acao acao, Long unidadeId, String unidadeNome, String usuarioLogin) {
        var registro = new AuditoriaAdmin();
        registro.ocorridoEm = Instant.now();
        registro.administradorId = ator.id;
        registro.administradorNome = ator.nome;
        registro.administradorLogin = ator.login;
        registro.acao = acao.name();
        registro.armazemId = unidadeId;
        registro.armazemNome = unidadeNome;
        registro.usuarioLogin = usuarioLogin;
        em.persist(registro);
    }

    public Pagina listar(Long antesDe, Long unidadeId) {
        administrador.exigir();
        var consulta = em.createQuery("""
                from AuditoriaAdmin a where a.id < :antesDe
                and (:unidadeId = -1 or a.armazemId = :unidadeId) order by a.id desc
                """, AuditoriaAdmin.class);
        var registros = consulta.setParameter("antesDe", antesDe != null ? antesDe : Long.MAX_VALUE)
                .setParameter("unidadeId", unidadeId != null ? unidadeId : -1L)
                .setMaxResults(TAMANHO_PAGINA + 1).getResultList();
        return new Pagina(registros.stream().limit(TAMANHO_PAGINA).map(Evento::from).toList(),
                registros.size() > TAMANHO_PAGINA);
    }
}
