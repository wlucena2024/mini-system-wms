package mini.system.wms.integracao;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class IntegracaoTipos {
    private IntegracaoTipos() {}

    public enum Escopo { PEDIDOS, RECEBIMENTOS, FATURAMENTO, ESTOQUE_LEITURA, ESTOQUE_AJUSTE, EXPEDICAO,
        DADOS_MESTRES_LEITURA, DADOS_MESTRES_ESCRITA, RASTREIO }
    public enum Evento {
        PEDIDO_CRIADO, PEDIDO_CONFIRMADO, RECEBIMENTO_CRIADO, RECEBIMENTO_CONFIRMADO,
        FATURAMENTO_REGISTRADO, EXPEDICAO_CRIADA, EXPEDICAO_CONFIRMADA, INVENTARIO_CONTADO, ESTOQUE_AJUSTADO,
        MOVIMENTACAO_ESTOQUE
    }
    public enum Autenticacao { NENHUMA, BASIC, BEARER }
    public enum Metodo { POST, PUT, PATCH }
    public enum Direcao { ENTRADA, SAIDA }

    public record NovaChave(@NotBlank @Size(max = 100) String nome, @NotEmpty Set<@NotNull Escopo> escopos,
            @Positive Long transportadoraId) {}
    public record Chave(UUID id, String nome, Set<Escopo> escopos, Instant criadoEm, Instant revogadoEm,
            Long transportadoraId) {}
    public record ChaveGerada(Chave credencial, String token) {}

    public record EditarDestino(@NotBlank @Size(max = 100) String nome,
            @NotBlank @Size(max = 1024) String url, @NotNull Metodo metodo,
            @NotBlank @Size(max = 160) String contentType, @NotNull Autenticacao autenticacao,
            @Size(max = 120) String usuario, @Size(max = 2048) String segredo,
            @NotEmpty Set<@NotNull Evento> eventos, @NotNull Boolean ativo) {}
    public record Destino(long id, String nome, String url, Metodo metodo, String contentType,
            Autenticacao autenticacao, String usuario, boolean segredoConfigurado, Set<Evento> eventos, boolean ativo) {}

    public record Log(long id, Instant criadoEm, Direcao direcao, String integracao, String evento, String metodo,
            String endpoint, int status, Integer tentativa, Long entregaId, long duracaoMs,
            String payload, String resposta) {}
}
