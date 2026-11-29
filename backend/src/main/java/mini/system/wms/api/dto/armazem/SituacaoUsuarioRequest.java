package mini.system.wms.api.dto.armazem;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import mini.system.wms.entity.enums.StatusArmazem;

public record SituacaoUsuarioRequest(@NotNull StatusArmazem status, @Size(max = 255) String motivo) {}
