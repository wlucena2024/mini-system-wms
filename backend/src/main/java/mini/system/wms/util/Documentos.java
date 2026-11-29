package mini.system.wms.util;

/**
 * Utilitarios de CPF e CNPJ: normalizacao e validacao dos digitos verificadores.
 */
public final class Documentos {

    private static final int[] PESOS_CNPJ_1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] PESOS_CNPJ_2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    private Documentos() {
    }

    /** Remove tudo que nao for digito. Nulo vira texto vazio. */
    public static String apenasDigitos(String valor) {
        return valor == null ? "" : valor.replaceAll("\\D", "");
    }

    public static boolean cpfValido(String valor) {
        String cpf = apenasDigitos(valor);
        if (cpf.length() != 11 || todosIguais(cpf)) {
            return false;
        }
        int d1 = digitoCpf(cpf.substring(0, 9));
        int d2 = digitoCpf(cpf.substring(0, 9) + d1);
        return cpf.charAt(9) - '0' == d1 && cpf.charAt(10) - '0' == d2;
    }

    public static boolean cnpjValido(String valor) {
        String cnpj = apenasDigitos(valor);
        if (cnpj.length() != 14 || todosIguais(cnpj)) {
            return false;
        }
        int d1 = digitoCnpj(cnpj.substring(0, 12), PESOS_CNPJ_1);
        int d2 = digitoCnpj(cnpj.substring(0, 12) + d1, PESOS_CNPJ_2);
        return cnpj.charAt(12) - '0' == d1 && cnpj.charAt(13) - '0' == d2;
    }

    private static int digitoCpf(String base) {
        int soma = 0;
        int peso = base.length() + 1;
        for (int i = 0; i < base.length(); i++) {
            soma += (base.charAt(i) - '0') * peso--;
        }
        int resto = (soma * 10) % 11;
        return resto == 10 ? 0 : resto;
    }

    private static int digitoCnpj(String base, int[] pesos) {
        int soma = 0;
        for (int i = 0; i < base.length(); i++) {
            soma += (base.charAt(i) - '0') * pesos[i];
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }

    private static boolean todosIguais(String digitos) {
        return digitos.chars().distinct().count() == 1;
    }
}
