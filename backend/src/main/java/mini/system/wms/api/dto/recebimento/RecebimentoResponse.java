package mini.system.wms.api.dto.recebimento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import mini.system.wms.entity.Recebimento;
import mini.system.wms.api.dto.cadastroProduto.ProdutoEmbalagemResponse;
import mini.system.wms.entity.enums.StatusRecebimento;

/**
 * Representação de resposta de um recebimento, com seus itens.
 */
public record RecebimentoResponse(
        Long id,
        String fornecedor,
        Long fornecedorId,
        Long previsaoId,
        LocalDate data,
        StatusRecebimento status,
        BigDecimal valorTotal,
        List<ItemResponse> itens,
        String notaFiscal, String motivoDivergencia, String divergenciaAprovadaPor, Boolean conferenciaObrigatoria) {

    /**
     * Item do recebimento na resposta.
     */
    public record ItemResponse(
            Long id,
            Long produtoId,
            String produtoCodigo,
            String produtoNome,
            int quantidade,
            Integer quantidadeRecebida,
            BigDecimal custoUnitario,
            BigDecimal valorTotal,
            String ean13,
            int quantidadeConferida,
            String unidadeSigla,
            List<ProdutoEmbalagemResponse> embalagens, String codigoLote, LocalDate validade) {
        @com.fasterxml.jackson.annotation.JsonProperty("valorUnitario")
        public BigDecimal valorUnitario() { return custoUnitario; }
    }

    public static RecebimentoResponse from(Recebimento entity) {
        List<ItemResponse> itens = entity.itens.stream()
                .map(item -> {
                    BigDecimal subtotal = item.custoUnitario == null ? BigDecimal.ZERO
                            : item.custoUnitario.multiply(BigDecimal.valueOf(item.quantidadeEfetiva()));
                    return new ItemResponse(
                            item.id,
                            item.produto != null ? item.produto.id : null,
                            item.produto != null ? item.produto.codigo : null,
                            item.produto != null ? item.produto.nome : null,
                            item.quantidade,
                            item.quantidadeRecebida,
                            item.custoUnitario,
                            subtotal.setScale(2, java.math.RoundingMode.HALF_UP),
                            item.produto != null ? item.produto.ean13Base() : null,
                            item.quantidadeConferida,
                            item.produto != null ? item.produto.unidadeMedida.sigla : null,
                            item.produto != null
                                    ? item.produto.embalagens.stream().map(ProdutoEmbalagemResponse::from).toList()
                                    : List.of(), item.codigoLote, item.validade);
                })
                .toList();
        BigDecimal total = itens.stream()
                .map(ItemResponse::valorTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new RecebimentoResponse(entity.id, entity.fornecedor, entity.fornecedorId, entity.previsaoId, entity.data, entity.status, total, itens,
                entity.notaFiscal, entity.motivoDivergencia, entity.divergenciaAprovadaPor, entity.conferenciaObrigatoria);
    }
}
