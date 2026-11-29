package mini.system.wms.api.dto.cadastroUnidade;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Payload de criação/atualização de unidade de medida. {@code ativo} é opcional
 * (default {@code true} quando ausente).
 */
public record CadastroUnidadeRequest(
        @NotBlank @Size(max = 10) String sigla,
        String descricao,
        Boolean ativo) {
}
