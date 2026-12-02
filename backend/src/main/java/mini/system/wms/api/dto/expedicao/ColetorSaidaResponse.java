package mini.system.wms.api.dto.expedicao;

import java.util.List;
import mini.system.wms.api.dto.cadastroProduto.ProdutoEmbalagemResponse;

public record ColetorSaidaResponse(Documento documento, List<Item> itens, String divergenciaPendente,
        CheckoutResponse checkout) {
    public record Documento(Long id, String pedidoNumero, String cliente, String transportadora,
            mini.system.wms.entity.enums.FluxoSaida fluxoSaida) {
        public Documento(Long id, String pedidoNumero, String cliente, String transportadora) {
            this(id, pedidoNumero, cliente, transportadora, null);
        }
    }

    public record Item(Long produtoId, String produtoCodigo, String produtoNome, String unidadeSigla,
            long quantidade, long quantidadeConferida, List<ProdutoEmbalagemResponse> embalagens,
            List<mini.system.wms.service.EnderecamentoService.Sugestao> enderecos,
            List<mini.system.wms.service.LoteEstoqueService.Separacao> lotes) {}
}
