package mini.system.wms.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DocumentosTest {

    @Test
    void cpfValidoComOuSemMascara() {
        assertTrue(Documentos.cpfValido("529.982.247-25"));
        assertTrue(Documentos.cpfValido("11144477735"));
    }

    @Test
    void cpfInvalido() {
        assertFalse(Documentos.cpfValido("111.111.111-11"));
        assertFalse(Documentos.cpfValido("529.982.247-24"));
        assertFalse(Documentos.cpfValido("123"));
        assertFalse(Documentos.cpfValido(null));
    }

    @Test
    void cnpjValidoComOuSemMascara() {
        assertTrue(Documentos.cnpjValido("11.222.333/0001-81"));
        assertTrue(Documentos.cnpjValido("11444777000161"));
    }

    @Test
    void cnpjInvalido() {
        assertFalse(Documentos.cnpjValido("11.111.111/1111-11"));
        assertFalse(Documentos.cnpjValido("11.222.333/0001-80"));
        assertFalse(Documentos.cnpjValido("123"));
        assertFalse(Documentos.cnpjValido(null));
    }

    @Test
    void apenasDigitosRemoveMascara() {
        assertEquals("52998224725", Documentos.apenasDigitos("529.982.247-25"));
        assertEquals("", Documentos.apenasDigitos(null));
    }
}
