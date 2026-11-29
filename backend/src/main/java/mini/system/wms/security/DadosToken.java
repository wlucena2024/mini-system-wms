package mini.system.wms.security;

import mini.system.wms.entity.enums.PerfilUsuario;

/** Conteudo validado de um token JWT. {@code armazemId} e nulo para o MASTER. */
public record DadosToken(Long usuarioId, PerfilUsuario perfil, Long armazemId, long versaoCredencial, String etapaMfa) {
}
