package mini.system.wms.security;

import static mini.system.wms.entity.enums.PermissaoTela.*;

import jakarta.ws.rs.HttpMethod;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AcessoNegadoException;

final class AcessoTelas {
    private AcessoTelas() {}

    static void exigir(Usuario usuario, String caminho, String metodo) {
        boolean leitura = HttpMethod.GET.equals(metodo) || HttpMethod.HEAD.equals(metodo);
        String rota = caminho.replaceAll(";[^/]*", "").replaceAll("/+$", "");
        String[] partes = rota.split("/", 4);
        if (partes.length < 3) negar();
        boolean permitido = switch (partes[2]) {
            case "alertas" -> ALERTAS.permite(usuario);
            case "agenda-docas" -> PORTARIA.permite(usuario);
            case "menu" -> (leitura && "/api/menu".equals(rota)) || usuario.perfil == PerfilUsuario.SUPERVISOR;
            case "demonstracao" -> usuario.armazem.demonstracao && (leitura || usuario.perfil == PerfilUsuario.SUPERVISOR);
            case "unidades" -> UNIDADES.permite(usuario);
            case "produtos" -> PRODUTOS.permite(usuario);
            case "estoque" -> ESTOQUE.permite(usuario) && (leitura || (HttpMethod.POST.equals(metodo)
                    && "/api/estoque/conciliacao".equals(rota) && usuario.perfil == PerfilUsuario.SUPERVISOR));
            case "enderecos", "retornos", "transferencias", "lotes" -> ESTOQUE.permite(usuario);
            case "inventarios" -> ESTOQUE.permite(usuario);
            case "movimentacoes" -> MOVIMENTACOES.permite(usuario);
            case "recebimentos" -> RECEBIMENTOS.permite(usuario);
            case "expedicoes", "fila-operacional", "cargas" -> EXPEDICOES.permite(usuario);
            case "estrategias" -> ESTRATEGIAS.permite(usuario) && (leitura || ESTRATEGIAS_EDITAR.permite(usuario));
            case "integracoes" -> INTEGRACOES.permite(usuario)
                    && ((rota.equals("/api/integracoes/logs") || rota.startsWith("/api/integracoes/logs/"))
                            ? leitura : usuario.perfil == PerfilUsuario.SUPERVISOR);
            case "dashboard" -> DASHBOARD.permite(usuario) && (leitura
                    || (HttpMethod.PUT.equals(metodo) && rota.startsWith("/api/dashboard/metas/")));
            case "financeiro" -> leitura && DASHBOARD.permite(usuario);
            case "pedidos" -> switch (rota) {
                case "/api/pedidos/reservas" -> leitura && RESERVAS.permite(usuario);
                case "/api/pedidos/relatorio" -> leitura && (DASHBOARD.permite(usuario) || PEDIDOS.permite(usuario));
                default -> rota.startsWith("/api/pedidos/reservas/") ? RESERVAS.permite(usuario) : PEDIDOS.permite(usuario);
            };
            case "catalogo" -> rota.equals("/api/catalogo/dados-mestres") || rota.startsWith("/api/catalogo/dados-mestres/")
                    ? DADOS_MESTRES.permite(usuario) : leitura && switch (rota) {
                case "/api/catalogo/clientes" -> PEDIDOS.permite(usuario);
                case "/api/catalogo/fornecedores" -> RECEBIMENTOS.permite(usuario);
                case "/api/catalogo/transportadoras" -> EXPEDICOES.permite(usuario);
                case "/api/catalogo/produtos-pedido" -> PEDIDOS.permite(usuario);
                case "/api/catalogo/produtos-recebimento" -> RECEBIMENTOS.permite(usuario);
                case "/api/catalogo/unidades-produto" -> PRODUTOS.permite(usuario);
                case "/api/catalogo/pedidos-expedicao" -> EXPEDICOES.permite(usuario);
                default -> false;
            };
            case "usuarios" -> usuario.perfil == PerfilUsuario.SUPERVISOR || usuario.gerenciaUsuarios;
            default -> false;
        };
        if (!permitido) negar();
    }

    private static void negar() {
        throw new AcessoNegadoException("Seu usuário não tem permissão para acessar esta tela ou operação.");
    }
}
