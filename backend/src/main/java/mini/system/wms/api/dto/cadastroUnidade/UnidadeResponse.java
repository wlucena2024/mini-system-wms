package mini.system.wms.api.dto.cadastroUnidade;

import mini.system.wms.entity.UnidadeMedida;

/**
 * Representação de resposta de uma unidade de medida.
 */
public record UnidadeResponse(
        Long id,
        String sigla,
        String descricao,
        boolean ativo) {

    public static UnidadeResponse from(UnidadeMedida entity) {
        return new UnidadeResponse(entity.id, entity.sigla, entity.descricao, entity.ativo);
    }
}
