package mini.system.wms.api.dto.armazem;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import mini.system.wms.entity.enums.PermissaoTela;

public record OperadorRequest(@NotBlank @Size(max = 150) String nome, @NotBlank @Size(max = 60) String login,
        Boolean gerenciaUsuarios, Set<@NotNull PermissaoTela> permissoesTelas,
        Boolean funcaoSeparador, Boolean funcaoConferente) {}
