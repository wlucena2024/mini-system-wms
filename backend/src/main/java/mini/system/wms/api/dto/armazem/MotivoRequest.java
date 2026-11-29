package mini.system.wms.api.dto.armazem;

import jakarta.validation.constraints.Size;

/** Motivo opcional ao suspender ou inativar (ex.: falta de pagamento da licenca). */
public record MotivoRequest(@Size(max = 255) String motivo) {
}
