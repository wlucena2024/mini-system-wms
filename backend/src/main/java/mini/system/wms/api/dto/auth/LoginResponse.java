package mini.system.wms.api.dto.auth;

/** Resposta do login: token JWT, instante de expiracao (ISO-8601 UTC) e usuario. */
public record LoginResponse(String token, String expiraEm, UsuarioLogadoResponse usuario, boolean mfaPendente) {
    public LoginResponse(String token, String expiraEm, UsuarioLogadoResponse usuario) {
        this(token, expiraEm, usuario, false);
    }
}
