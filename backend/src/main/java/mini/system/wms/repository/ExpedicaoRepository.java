package mini.system.wms.repository;

import java.time.LocalDate;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.api.dto.expedicao.ExpedicaoResponse;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.integracao.IntegracaoEventos;
import mini.system.wms.integracao.IntegracaoTipos.Evento;

/**
 * Repositório de expedições.
 */
@ApplicationScoped
public class ExpedicaoRepository implements PanacheRepository<Expedicao> {
    @Inject IntegracaoEventos integracoes;

    /**
     * Busca a expedição vinculada a um pedido (no máximo uma — FK único).
     */
    public Optional<Expedicao> findByPedidoId(Long pedidoId) {
        return find("pedido.id", pedidoId).firstResultOptional();
    }

    /** O chamador deve manter o bloqueio de escrita do pedido até o commit. */
    public Expedicao criarPendente(Pedido pedido, String transportadora, String observacao) {
        var expedicao = new Expedicao();
        expedicao.pedido = pedido;
        expedicao.data = LocalDate.now();
        expedicao.status = StatusExpedicao.PENDENTE;
        expedicao.transportadora = transportadora;
        expedicao.observacao = observacao;
        persist(expedicao);
        integracoes.emitir(Evento.EXPEDICAO_CRIADA, ExpedicaoResponse.from(expedicao));
        return expedicao;
    }
}
