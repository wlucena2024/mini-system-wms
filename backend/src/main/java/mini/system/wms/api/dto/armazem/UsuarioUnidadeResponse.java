package mini.system.wms.api.dto.armazem;

import java.time.LocalDateTime;
import java.util.List;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.PermissaoTela;

public record UsuarioUnidadeResponse(Long id, String nome, String login, PerfilUsuario perfil, boolean ativo,
        boolean trocaSenhaObrigatoria, LocalDateTime ultimoLoginEm, boolean gerenciaUsuarios, String motivoSuspensao,
        List<PermissaoTela> permissoesTelas, boolean funcaoSeparador, boolean funcaoConferente) {
    public static UsuarioUnidadeResponse from(Usuario usuario) {
        return new UsuarioUnidadeResponse(usuario.id, usuario.nome, usuario.login, usuario.perfil,
                usuario.ativo && usuario.motivoSuspensao == null, usuario.trocaSenhaObrigatoria, usuario.ultimoLoginEm,
                usuario.gerenciaUsuarios, usuario.motivoSuspensao, PermissaoTela.listar(usuario),
                usuario.funcaoSeparador, usuario.funcaoConferente);
    }
}
