package mini.system.wms.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class TotpTest {
    @Test
    void codigosDeSeisDigitosConferemComVetoresSha1DoRfc6238() {
        byte[] segredo = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        assertEquals("287082", Totp.codigo(segredo, 59 / 30));
        assertEquals("081804", Totp.codigo(segredo, 1_111_111_109L / 30));
        assertEquals("050471", Totp.codigo(segredo, 1_111_111_111L / 30));
        assertEquals(1L, Totp.validar(segredo, "287082", 59, null));
        assertNull(Totp.validar(segredo, "287082", 59, 1L));
    }
}
