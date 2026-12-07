package mini.system.wms.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.WebApplicationException;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.security.AdministradorAutenticado;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.LimiteAutenticacao;
import mini.system.wms.security.SenhaService;

@ApplicationScoped
public class LicencasService {
    public record PainelUnidade(LicencasRegistro.Resumo licencas, List<LicencasRegistro.Compra> compras) {}
    public record DestinoPix(String id, String nome, String chaveMascarada) {}
    public record Caixa(BigDecimal precoUnitario, boolean integrado, boolean sandbox, List<DestinoPix> destinos,
            List<LicencasRegistro.Compra> compras, List<LicencasRegistro.Saque> saques) {}
    public record Saldo(BigDecimal disponivel) {}

    private final LicencasRegistro registro;
    private final AsaasLicencas asaas;
    private final ArmazemAutenticado armazem;
    private final AdministradorAutenticado administrador;
    private final SenhaService senhas;
    private final LimiteAutenticacao limiteAutenticacao;

    public LicencasService(LicencasRegistro registro, AsaasLicencas asaas, ArmazemAutenticado armazem,
            AdministradorAutenticado administrador, SenhaService senhas, LimiteAutenticacao limiteAutenticacao) {
        this.registro = registro;
        this.asaas = asaas;
        this.armazem = armazem;
        this.administrador = administrador;
        this.senhas = senhas;
        this.limiteAutenticacao = limiteAutenticacao;
    }

    public PainelUnidade unidade() {
        return painel(gestor().armazem.id);
    }

    public PainelUnidade unidadeAdmin(long id) {
        administrador.exigir();
        return painel(id);
    }

    private PainelUnidade painel(long id) {
        return new PainelUnidade(registro.resumo(id), registro.compras(id));
    }

    public LicencasRegistro.Compra comprar(UUID id, int quantidade, BigDecimal preco) {
        var reserva = registro.reservarCompra(gestor(), id, quantidade, preco);
        var compra = reserva.compra();
        if (!reserva.enviar()) return LicencasRegistro.Compra.de(compra);
        JsonNode pagamento;
        try {
            pagamento = asaas.criarCobranca(compra.armazemId, reserva.nome(), reserva.documento(), id, quantidade, compra.total());
        } catch (AsaasLicencas.FalhaAsaas falha) {
            if (falha.recusado) registro.falharCompra(id);
            throw falha;
        }
        return registro.confirmarCompra(id, pagamento);
    }

    public LicencasRegistro.Compra consultarCompra(UUID id, boolean admin) {
        Long unidadeId = null;
        if (admin) administrador.exigir();
        else unidadeId = gestor().armazem.id;
        var compra = registro.buscarCompra(id, unidadeId);
        if ("FALHA".equals(compra.estado) || "ESTORNADA".equals(compra.estado)) {
            return LicencasRegistro.Compra.de(compra);
        }
        JsonNode atual = compra.pagamentoId == null ? asaas.buscarCobranca(id) : asaas.pagamento(compra.pagamentoId);
        return atual == null ? LicencasRegistro.Compra.de(compra) : registro.confirmarCompra(id, atual);
    }

    public Caixa caixa() {
        administrador.exigir();
        return new Caixa(registro.preco(), asaas.disponivel(), asaas.homologacao(), asaas.destinos().stream()
                .map(d -> new DestinoPix(d.id(), d.nome(), d.mascara())).toList(), registro.compras(null), registro.saques());
    }

    public Saldo saldo() {
        administrador.exigir();
        return new Saldo(asaas.saldo());
    }

    public Caixa alterarPreco(BigDecimal preco) {
        administrador.exigir();
        registro.alterarPreco(preco);
        return caixa();
    }

    public PainelUnidade alterarLimite(long unidadeId, int quantidade) {
        administrador.exigir();
        registro.alterarLimite(unidadeId, quantidade);
        return painel(unidadeId);
    }

    public LicencasRegistro.Saque sacar(UUID id, BigDecimal valor, String destino, String senha) {
        var ator = administrador.exigir();
        limiteAutenticacao.verificarRepasse(ator.login);
        if (senha.getBytes(StandardCharsets.UTF_8).length > 72 || !senhas.confere(senha, ator.senhaHash)) {
            throw new AcessoNegadoException("A senha do administrador não confere.");
        }
        if (!asaas.disponivel()) throw new WebApplicationException("Integração de pagamentos indisponível.", 503);
        var beneficiario = asaas.destinos().stream().filter(d -> d.id().equals(destino)).findFirst()
                .orElseThrow(() -> new BusinessException("A conta de destino Pix não está configurada."));
        var reserva = registro.reservarSaque(ator.login, id, valor, destino);
        if (!reserva.enviar()) return LicencasRegistro.Saque.de(reserva.saque());
        try {
            if (valor.compareTo(asaas.saldo()) > 0) throw new ConflictException("O valor é maior que o saldo disponível no Asaas.");
        } catch (RuntimeException erro) {
            registro.falharSaque(id);
            throw erro;
        }
        JsonNode transferencia;
        try {
            transferencia = asaas.transferir(id, valor, beneficiario);
        } catch (AsaasLicencas.FalhaAsaas falha) {
            if (falha.recusado) registro.falharSaque(id);
            throw falha;
        }
        return registro.confirmarSaque(id, transferencia);
    }

    public LicencasRegistro.Saque consultarSaque(UUID id) {
        administrador.exigir();
        var saque = registro.buscarSaque(id);
        if (List.of("FALHA", "CANCELADA", "CONCLUIDA").contains(saque.estado)) return LicencasRegistro.Saque.de(saque);
        JsonNode atual = saque.transferenciaId == null ? asaas.buscarTransferencia(id, saque.criadoEm)
                : asaas.transferencia(saque.transferenciaId);
        return atual == null ? LicencasRegistro.Saque.de(saque) : registro.confirmarSaque(id, atual);
    }

    public void webhook(String token, JsonNode corpo) {
        asaas.validarWebhook(token);
        String evento = corpo.path("event").asText();
        if (evento.startsWith("PAYMENT_")) {
            JsonNode dados = corpo.path("payment");
            String remoto = dados.path("id").asText();
            UUID id = idReferencia(dados, AsaasLicencas.COMPRA);
            if (id == null && !remoto.isBlank()) id = registro.compraPorPagamento(remoto);
            if (id != null) registro.confirmarCompra(id, asaas.pagamento(remoto));
        } else if (evento.startsWith("TRANSFER_")) {
            JsonNode dados = corpo.path("transfer");
            String remoto = dados.path("id").asText();
            UUID id = idReferencia(dados, AsaasLicencas.SAQUE);
            if (id == null && !remoto.isBlank()) id = registro.saquePorTransferencia(remoto);
            if (id != null) registro.confirmarSaque(id, asaas.transferencia(remoto));
        }
    }

    private static UUID idReferencia(JsonNode dados, String prefixo) {
        String referencia = dados.path("externalReference").asText();
        if (referencia.startsWith(prefixo)) {
            try {
                return UUID.fromString(referencia.substring(prefixo.length()));
            } catch (IllegalArgumentException ignorado) {
                return null;
            }
        }
        return null;
    }

    private Usuario gestor() {
        Usuario usuario = armazem.exigirUsuario();
        if (usuario.perfil != PerfilUsuario.SUPERVISOR && !usuario.gerenciaUsuarios) {
            throw new AcessoNegadoException("A compra de licenças é restrita à supervisão da unidade.");
        }
        return usuario;
    }
}
