package mini.system.wms.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import mini.system.wms.exception.BusinessException;

/** CSV com separador ponto e vírgula e campos citados em uma linha. */
final class CamposCsv {
    private static final Pattern CAMPO = Pattern.compile("\\G(?:\"((?:[^\"]++|\"\")*+)\"|([^\";]*+))(;|$)");

    private CamposCsv() {}

    static List<String> ler(String linha, int quantidade, String erro) {
        var campos = new ArrayList<String>();
        var tokens = CAMPO.matcher(linha);
        while (tokens.find()) {
            String citado = tokens.group(1);
            campos.add((citado == null ? tokens.group(2) : citado.replace("\"\"", "\"")).strip());
            if (tokens.group(3).isEmpty() && tokens.end() == linha.length() && campos.size() == quantidade) return campos;
        }
        throw new BusinessException(erro);
    }
}
