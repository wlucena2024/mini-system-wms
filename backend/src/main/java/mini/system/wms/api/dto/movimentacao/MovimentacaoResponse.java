package mini.system.wms.api.dto.movimentacao;

import java.time.LocalDateTime;
import java.util.UUID;

import mini.system.wms.entity.MovimentacaoEstoque;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;

/**
 * Representação de resposta de uma linha do livro-razão de estoque. Não expõe a
 * entidade diretamente; o {@code transacaoId} agrupa as movimentações de uma
 * mesma operação de negócio.
 */
public record MovimentacaoResponse(
        Long id,
        UUID transacaoId,
        Long produtoId,
        String produtoCodigo,
        String produtoNome,
        TipoMovimentacao tipo,
        int quantidade,
        LocalDateTime dataHora,
        OrigemDocumento origemTipo,
        Long origemId,
        String origemNumero,
        String observacao) {

    public static MovimentacaoResponse from(MovimentacaoEstoque entity) {
        return new MovimentacaoResponse(
                entity.id,
                entity.transacaoId,
                entity.produto != null ? entity.produto.id : null,
                entity.produto != null ? entity.produto.codigo : null,
                entity.produto != null ? entity.produto.nome : null,
                entity.tipo,
                entity.quantidade,
                entity.dataHora,
                entity.origemTipo,
                entity.origemId,
                entity.origemNumero,
                entity.observacao);
    }
}
