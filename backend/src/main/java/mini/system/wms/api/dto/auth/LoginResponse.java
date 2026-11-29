package mini.system.wms.api.dto.auth;

/** Resposta do login: token JWT, instante de expiracao (ISO-8601 UTC) e usuario. */
public record LoginResponse(String token, String expiraEm, UsuarioLogadoResponse usuario) {
}
