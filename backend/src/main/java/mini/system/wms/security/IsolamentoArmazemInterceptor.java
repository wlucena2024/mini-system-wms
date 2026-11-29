package mini.system.wms.security;

import io.quarkus.runtime.LaunchMode;
import jakarta.annotation.Priority;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import jakarta.persistence.EntityManager;

import org.eclipse.microprofile.config.inject.ConfigProperty;

@OperacaoArmazem
@Interceptor
// Executa depois de @Transactional, antes das consultas do recurso.
@Priority(Interceptor.Priority.PLATFORM_BEFORE + 250)
public class IsolamentoArmazemInterceptor {

    private final ArmazemAutenticado armazem;
    private final EntityManager entityManager;
    private final boolean segurancaHabilitada;

    public IsolamentoArmazemInterceptor(ArmazemAutenticado armazem, EntityManager entityManager,
            @ConfigProperty(name = "wms.security.enabled", defaultValue = "true") boolean segurancaHabilitada) {
        this.armazem = armazem;
        this.entityManager = entityManager;
        this.segurancaHabilitada = segurancaHabilitada;
    }

    @AroundInvoke
    Object executar(InvocationContext contexto) throws Exception {
        if (segurancaHabilitada || LaunchMode.current() != LaunchMode.TEST) {
            // A função é criada pela migração que instala as políticas de isolamento.
            entityManager.createNativeQuery("select public.wms_definir_unidade(?1)")
                    .setParameter(1, armazem.exigirId())
                    .getSingleResult();
        }
        return contexto.proceed();
    }
}
