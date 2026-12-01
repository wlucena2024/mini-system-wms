package mini.system.wms.integracao;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;

@ApplicationScoped
class IntegracaoDespacho {
    private static final Logger LOG = Logger.getLogger(IntegracaoDespacho.class);
    private final IntegracaoFila fila;
    private final IntegracaoHttp http;
    private final boolean habilitado;
    private ScheduledExecutorService executor;

    IntegracaoDespacho(IntegracaoFila fila, IntegracaoHttp http,
            @ConfigProperty(name = "wms.integracao.envios", defaultValue = "true") boolean habilitado) {
        this.fila = fila;
        this.http = http;
        this.habilitado = habilitado;
    }

    void iniciar(@Observes StartupEvent evento) {
        if (!habilitado) return;
        executor = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("pontewms-integracoes").factory());
        executor.scheduleWithFixedDelay(this::processar, 5, 2, TimeUnit.SECONDS);
    }

    void encerrar(@Observes ShutdownEvent evento) {
        if (executor != null) executor.shutdownNow();
    }

    void processar() {
        try {
            for (Long unidade : fila.unidadesAtivas()) {
                for (int i = 0; i < 10 && !Thread.currentThread().isInterrupted(); i++) {
                    var entrega = fila.reservar(unidade);
                    if (entrega == null) break;
                    long inicio = System.nanoTime();
                    var resultado = http.enviar(entrega);
                    fila.concluir(unidade, entrega, resultado,
                            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio));
                }
            }
        } catch (RuntimeException erro) {
            LOG.warnf("Fila de integrações temporariamente indisponível (%s).", erro.getClass().getSimpleName());
        }
    }
}
