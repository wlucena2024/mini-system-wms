package mini.system.wms.api.dto.auth;

import java.util.List;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.TipoArmazem;

/** Dados do usuario autenticado (sem qualquer informacao de senha). */
public record UsuarioLogadoResponse(
        Long id,
        String nome,
        String login,
        PerfilUsuario perfil,
        Long armazemId,
        String armazemNome,
        String armazemSlug,
        TipoArmazem armazemTipo,
        boolean trocaSenhaObrigatoria,
        boolean gerenciaUsuarios,
        List<PermissaoTela> permissoesTelas, boolean demonstracao) {

    public static UsuarioLogadoResponse from(Usuario usuario) {
        return new UsuarioLogadoResponse(
                usuario.id,
                usuario.nome,
                usuario.login,
                usuario.perfil,
                usuario.armazem != null ? usuario.armazem.id : null,
                usuario.armazem != null ? usuario.armazem.nome : null,
                usuario.armazem != null ? usuario.armazem.slug : null,
                usuario.armazem != null ? usuario.armazem.tipo : null,
                usuario.trocaSenhaObrigatoria,
                usuario.gerenciaUsuarios,
                PermissaoTela.listar(usuario), usuario.armazem != null && usuario.armazem.demonstracao);
    }
}
