package mini.system.wms.integracao;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.sql.Timestamp;

final class IntegracaoSql {
    private IntegracaoSql() {}

    static Instant instante(Object valor) {
        return switch (valor) {
            case null -> null;
            case Instant instant -> instant;
            case OffsetDateTime offset -> offset.toInstant();
            case Timestamp timestamp -> timestamp.toInstant();
            default -> throw new IllegalStateException("Data inesperada na integração: " + valor.getClass().getSimpleName());
        };
    }

    static Integer inteiro(Object valor) {
        return valor == null ? null : ((Number) valor).intValue();
    }

    static Long longo(Object valor) {
        return valor == null ? null : ((Number) valor).longValue();
    }
}
