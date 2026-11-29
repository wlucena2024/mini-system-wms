package mini.system.wms.service;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;

import mini.system.wms.api.dto.financeiro.ResumoFinanceiroResponse;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.repository.RecebimentoRepository;

/**
 * Resumo financeiro do período. Mesma regra de período do relatório de pedidos
 * (datas inclusivas). Entradas = recebimentos CONFIRMADOS; vendas = pedidos
 * RESERVADO/BAIXADO/EXPEDIDO (CANCELADO é excluído). Total movimentado =
 * entradas + vendas.
 */
@ApplicationScoped
public class FinanceiroService {

    private final RecebimentoRepository recebimentoRepository;
    private final PedidoRepository pedidoRepository;

    public FinanceiroService(RecebimentoRepository recebimentoRepository,
                             PedidoRepository pedidoRepository) {
        this.recebimentoRepository = recebimentoRepository;
        this.pedidoRepository = pedidoRepository;
    }

    public ResumoFinanceiroResponse resumo(LocalDate inicio, LocalDate fim) {
        if (inicio == null || fim == null) {
            throw new BusinessException("Informe as datas de início e fim do período.");
        }
        if (inicio.isAfter(fim)) {
            throw new BusinessException("A data inicial não pode ser maior que a final.");
        }

        BigDecimal entradas = recebimentoRepository.somarValorConfirmado(inicio, fim);

        BigDecimal vendasFisico = BigDecimal.ZERO;
        BigDecimal vendasVirtual = BigDecimal.ZERO;
        for (PedidoRepository.TipoValor item : pedidoRepository.somarValorPorTipo(inicio, fim)) {
            if (item.tipo() == TipoPedido.FISICO) {
                vendasFisico = item.valor();
            } else if (item.tipo() == TipoPedido.VIRTUAL) {
                vendasVirtual = item.valor();
            }
        }
        BigDecimal vendas = vendasFisico.add(vendasVirtual);

        return new ResumoFinanceiroResponse(
                entradas, vendasFisico, vendasVirtual, vendas, entradas.add(vendas), inicio, fim);
    }
}
