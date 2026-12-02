package mini.system.wms.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class HorarioOperacional {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private HorarioOperacional() {}

    public static LocalDate hoje() {
        return LocalDate.now(FUSO);
    }

    public static LocalDateTime agora() {
        return LocalDateTime.now(FUSO);
    }
}