package mini.system.wms.api.dto.expedicao;

public record EdicaoExpedicaoRequest(String transportadora, String observacao, @jakarta.validation.constraints.Positive Long transportadoraId) {
    public EdicaoExpedicaoRequest(String transportadora, String observacao) {
        this(transportadora, observacao, null);
    }
}
