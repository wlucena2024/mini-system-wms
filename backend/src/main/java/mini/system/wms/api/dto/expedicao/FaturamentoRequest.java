package mini.system.wms.api.dto.expedicao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record FaturamentoRequest(
        @NotBlank @Pattern(regexp = "[0-9]{1,9}") String numero,
        @NotBlank @Pattern(regexp = "[0-9]{1,3}") String serie,
        @NotBlank @Pattern(regexp = "[0-9]{44}") String chaveAcesso) {}
