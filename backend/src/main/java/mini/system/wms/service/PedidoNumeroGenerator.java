package mini.system.wms.service;

import jakarta.enterprise.context.ApplicationScoped;

import mini.system.wms.entity.EstrategiaPedido;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.repository.PedidoRepository;

/**
 * Gerador de número de pedido, usado DENTRO da transação de
 * {@link PedidoService#criar}. Calcula o próximo número a partir da estratégia
 * de pedido (prefixo/inicial/incremento por tipo) e do maior sufixo já usado
 * para aquele prefixo, revalidando a unicidade e avançando em caso de colisão
 * (lacunas toleradas, duplicatas rejeitadas) — AC-8.
 *
 * <p>Resolução de NIT-3: nesta fase a numeração é SEMPRE automática. O flag
 * {@code numeracaoAutomaticaAtiva=false} da estratégia é tratado como não
 * suportado nesta fase e deliberadamente IGNORADO — o gerador continua
 * auto-numerando. Numeração manual fica para uma fase futura.</p>
 */
@ApplicationScoped
public class PedidoNumeroGenerator {

    private final PedidoRepository pedidoRepository;

    public PedidoNumeroGenerator(PedidoRepository pedidoRepository) {
        this.pedidoRepository = pedidoRepository;
    }

    /**
     * Gera o próximo número único para o tipo informado, segundo a estratégia.
     *
     * @param estrategia estratégia de pedido vigente (prefixo/inicial/incremento)
     * @param tipo       físico (prefixo físico) ou virtual (prefixo virtual)
     * @return número formatado {@code prefixo + número}, garantidamente único
     */
    public String gerar(EstrategiaPedido estrategia, TipoPedido tipo) {
        // NIT-3: numeracaoAutomaticaAtiva é intencionalmente ignorado nesta fase;
        // a numeração é sempre automática.
        String prefixo = tipo == TipoPedido.FISICO
                ? estrategia.prefixoFisico
                : estrategia.prefixoVirtual;
        int inicial = tipo == TipoPedido.FISICO
                ? estrategia.numeroInicialFisico
                : estrategia.numeroInicialVirtual;
        int incremento = estrategia.incremento;

        int maxAtual = pedidoRepository.maxNumeroForPrefix(prefixo);
        // Sem pedidos ainda (max 0): parte do valor inicial. Caso contrário,
        // avança o incremento a partir do maior sufixo existente.
        int base = Math.max(maxAtual, inicial - incremento);
        int proximo = base + incremento;

        // Revalida unicidade dentro da transação do chamador; em colisão
        // (lacunas toleradas, duplicatas rejeitadas) avança o incremento.
        String numero = prefixo + proximo;
        while (pedidoRepository.existsByNumero(numero)) {
            proximo += incremento;
            numero = prefixo + proximo;
        }
        return numero;
    }
}
