package mini.system.wms.entity.enums;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import mini.system.wms.entity.Usuario;

public enum PermissaoTela {
    DASHBOARD(0), ALERTAS(1), UNIDADES(2), PRODUTOS(3), PEDIDOS(4), RESERVAS(5),
    RECEBIMENTOS(6), EXPEDICOES(7), ESTOQUE(8), MOVIMENTACOES(9), ESTRATEGIAS(10), ESTRATEGIAS_EDITAR(11),
    INTEGRACOES(12), DADOS_MESTRES(13), PORTARIA(14);

    private final long bit;

    PermissaoTela(int posicao) {
        bit = 1L << posicao;
    }

    private static final long TODAS = mascara(Arrays.asList(values()));
    // Conjunto das telas existentes antes da primeira migração de permissões.
    private static final long LEGADO = (1L << 11) - 1;

    public static long mascara(Collection<PermissaoTela> permissoes) {
        long valor = 0;
        for (var permissao : permissoes) valor |= permissao.bit;
        return valor;
    }

    public static long efetivas(Usuario usuario) {
        long permissoes = switch (usuario.perfil) {
            case MASTER -> 0;
            case SUPERVISOR -> usuario.permissoesTelas != null ? usuario.permissoesTelas & TODAS : TODAS;
            case OPERADOR -> usuario.permissoesTelas != null ? usuario.permissoesTelas : LEGADO;
        };
        return usuario.armazem != null && usuario.armazem.demonstracao ? permissoes & ~INTEGRACOES.bit : permissoes;
    }

    public boolean permite(Usuario usuario) {
        return (efetivas(usuario) & bit) != 0;
    }

    public static List<PermissaoTela> listar(Usuario usuario) {
        long mascara = efetivas(usuario);
        return Arrays.stream(values()).filter(permissao -> (mascara & permissao.bit) != 0).toList();
    }
}
