package mini.system.wms.api.dto;

import java.util.List;
import java.util.function.Function;

import io.quarkus.hibernate.orm.panache.PanacheQuery;
import mini.system.wms.exception.BusinessException;

public record PaginaConsulta<T>(List<T> registros, boolean temMais) {
    public static <T> PaginaConsulta<T> consultar(PanacheQuery<T> consulta, int pagina, int limite) {
        if (limite < 1 || limite > 100 || pagina < 0 || pagina > (Integer.MAX_VALUE - limite - 1) / limite) {
            throw new BusinessException("Informe uma página não negativa e um limite entre 1 e 100.");
        }
        int inicio = pagina * limite;
        var registros = consulta.range(inicio, inicio + limite).list();
        if (registros.size() <= limite) return new PaginaConsulta<>(registros, false);
        return new PaginaConsulta<>(List.copyOf(registros.subList(0, limite)), true);
    }

    public <R> PaginaConsulta<R> mapear(Function<T, R> aplicar) {
        return new PaginaConsulta<>(registros.stream().map(aplicar).toList(), temMais);
    }

    public static String padraoBusca(String busca) {
        if (busca == null || busca.isBlank()) return null;
        String termo = java.text.Normalizer.normalize(busca.strip(), java.text.Normalizer.Form.NFD)
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[\\u0300-\\u036f]", "");
        if (termo.length() > 160) throw new BusinessException("Limite a busca a 160 caracteres.");
        return "%" + termo.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
