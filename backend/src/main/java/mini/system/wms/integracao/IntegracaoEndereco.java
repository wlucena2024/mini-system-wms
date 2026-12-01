package mini.system.wms.integracao;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

import mini.system.wms.exception.BusinessException;

final class IntegracaoEndereco {
    private static final Pattern HOST = Pattern.compile(
            "^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)*\\.[a-z][a-z0-9-]*[a-z0-9]$");

    private IntegracaoEndereco() {}

    static URI validar(String url) {
        URI uri;
        try {
            uri = URI.create(url.strip());
        } catch (IllegalArgumentException invalido) {
            throw erro();
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || uri.getFragment() != null
                || (uri.getPort() != -1 && uri.getPort() != 443) || !HOST.matcher(host).matches()) throw erro();
        if (host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")
                || host.endsWith(".onion") || host.endsWith(".lan") || host.endsWith(".test")
                || host.endsWith(".invalid") || host.endsWith(".home") || host.endsWith(".example")) throw erro();
        return uri;
    }

    static InetAddress resolver(URI uri) throws UnknownHostException {
        InetAddress[] enderecos = InetAddress.getAllByName(uri.getHost());
        if (enderecos.length == 0 || Arrays.stream(enderecos).anyMatch(endereco -> !publico(endereco))) throw erro();
        return enderecos[0];
    }

    static boolean publico(InetAddress ip) {
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                || ip.isSiteLocalAddress() || ip.isMulticastAddress()) return false;
        byte[] bytes = ip.getAddress();
        int a = Byte.toUnsignedInt(bytes[0]);
        int b = Byte.toUnsignedInt(bytes[1]);
        int c = Byte.toUnsignedInt(bytes[2]);
        if (ip instanceof Inet4Address) {
            return a > 0 && a < 224 && a != 10 && a != 127
                    && !(a == 100 && b >= 64 && b <= 127) && !(a == 169 && b == 254)
                    && !(a == 172 && b >= 16 && b <= 31) && !(a == 192 && b == 168)
                    && !(a == 192 && b == 0 && (c == 0 || c == 2)) && !(a == 192 && b == 88 && c == 99)
                    && !(a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)))
                    && !(a == 203 && b == 0 && c == 113);
        }
        return (a & 0xe0) == 0x20 && !(a == 0x20 && (b == 0x02
                || (b == 0x01 && (c < 0x02 || (c == 0x0d && Byte.toUnsignedInt(bytes[3]) == 0xb8)))));
    }

    private static BusinessException erro() {
        return new BusinessException("Informe um destino HTTPS público na porta 443, com nome de domínio e sem credenciais na URL.");
    }
}
