package mini.system.wms.api.dto.armazem;

import java.util.Set;

import jakarta.validation.constraints.NotNull;
import mini.system.wms.entity.enums.PermissaoTela;

public record MeuAcessoRequest(
        @NotNull Set<@NotNull PermissaoTela> permissoesTelas,
        @NotNull Boolean funcaoSeparador,
        @NotNull Boolean funcaoConferente) {}
