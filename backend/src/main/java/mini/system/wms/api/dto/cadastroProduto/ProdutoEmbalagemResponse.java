package mini.system.wms.api.dto.cadastroProduto;

import mini.system.wms.entity.ProdutoEmbalagem;

public record ProdutoEmbalagemResponse(
        Long unidadeMedidaId, String sigla, String ean13, int quantidadeNaBase,
        int fatorConversao, boolean base, ComposicaoPalete palete, boolean codigoInterno) {

    public static ProdutoEmbalagemResponse from(ProdutoEmbalagem embalagem) {
        return new ProdutoEmbalagemResponse(embalagem.unidadeMedida.id, embalagem.unidadeMedida.sigla,
                embalagem.ean13, embalagem.fatorConversao,
                embalagem.fatorConversao,
                embalagem.unidadeMedida.id.equals(embalagem.produto.unidadeMedida.id), ComposicaoPalete.from(embalagem),
                embalagem.codigoInterno);
    }
}
