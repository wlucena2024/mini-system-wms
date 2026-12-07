package mini.system.wms.resource;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.entity.Usuario;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.AuthService;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/menu")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MenuUnidadeResource {
    private static final String ROTA = "/[a-z0-9-]+(?:/[a-z0-9-]+)*";
    public record Grupo(@NotBlank @Size(max = 50) String nome,
            @NotNull @Size(max = 80) List<@NotNull @Size(max = 120) @Pattern(regexp = ROTA) String> rotas) {}
    public record Preferencias(@NotNull @Size(max = 24) List<@NotNull @Valid Grupo> grupos,
            @NotNull @Size(max = 24) List<@NotNull @Size(max = 120) @Pattern(regexp = ROTA) String> atalhos,
            @NotNull @Size(max = 80) List<@NotNull @Size(max = 120) @Pattern(regexp = ROTA) String> ocultas) {}
    public record Configuracao(long versao, Preferencias preferencias) {}
    public record Senha(@NotBlank @Size(max = 72) String senha) {}
    public record Autorizacao(UUID codigo, LocalDateTime expiraEm, Configuracao configuracao) {}
    public record Edicao(@NotNull UUID codigo, @PositiveOrZero long versao, @NotNull @Valid Preferencias preferencias) {}

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final AuthService auth;
    private final ObjectMapper json;

    public MenuUnidadeResource(EntityManager em, ArmazemAutenticado autenticado, AuthService auth, ObjectMapper json) {
        this.em = em;
        this.autenticado = autenticado;
        this.auth = auth;
        this.json = json;
    }

    @GET
    public Configuracao consultar() throws JsonProcessingException {
        var linha = (Object[]) em.createNativeQuery("""
                select versao, cast(configuracao as text) from menu_unidade where armazem_id = :unidade
                """).setParameter("unidade", autenticado.exigirUsuario().armazem.id).getSingleResultOrNull();
        return linha == null ? new Configuracao(0, new Preferencias(List.of(), List.of(), List.of()))
                : new Configuracao(((Number) linha[0]).longValue(), json.readValue((String) linha[1], Preferencias.class));
    }

    @POST @Path("/autorizar")
    public Response autorizar(@HeaderParam("Authorization") String sessao, @NotNull @Valid Senha dados)
            throws JsonProcessingException {
        var titular = titular();
        auth.autorizarReabertura(new LoginRequest(titular.login, dados.senha()), titular);
        var codigo = UUID.randomUUID();
        var validade = HorarioOperacional.agora().plusMinutes(10);
        em.createNativeQuery("""
                insert into menu_autorizacao (armazem_id, usuario_id, assinatura, expira_em)
                values (:unidade, :usuario, :assinatura, :expira)
                on conflict (armazem_id, usuario_id) do update
                    set assinatura = excluded.assinatura, expira_em = excluded.expira_em
                """).setParameter("unidade", titular.armazem.id).setParameter("usuario", titular.id)
                .setParameter("assinatura", assinatura(codigo, sessao)).setParameter("expira", validade).executeUpdate();
        return Response.ok(new Autorizacao(codigo, validade, consultar())).header("Cache-Control", "no-store").build();
    }

    @PUT
    public Configuracao salvar(@HeaderParam("Authorization") String sessao, @NotNull @Valid Edicao edicao)
            throws JsonProcessingException {
        var titular = titular();
        var autorizado = em.createNativeQuery("""
                select usuario_id from menu_autorizacao where armazem_id = :unidade and usuario_id = :usuario
                    and assinatura = :assinatura and expira_em > :agora
                for update
                """).setParameter("unidade", titular.armazem.id).setParameter("usuario", titular.id)
                .setParameter("assinatura", assinatura(edicao.codigo(), sessao))
                .setParameter("agora", HorarioOperacional.agora()).getSingleResultOrNull();
        if (autorizado == null) throw new AcessoNegadoException("Confirme a senha do supervisor titular para editar o menu.");
        validar(edicao.preferencias());
        String sql = edicao.versao() == 0 ? """
                insert into menu_unidade (armazem_id, configuracao, versao) values (:unidade, cast(:config as jsonb), 1)
                on conflict do nothing
                """ : """
                update menu_unidade set configuracao = cast(:config as jsonb), versao = versao + 1
                where armazem_id = :unidade and versao = :versao
                """;
        var gravacao = em.createNativeQuery(sql).setParameter("unidade", titular.armazem.id)
                .setParameter("config", json.writeValueAsString(edicao.preferencias()));
        if (edicao.versao() != 0) gravacao.setParameter("versao", edicao.versao());
        if (gravacao.executeUpdate() != 1) throw new ConflictException("O menu mudou. Confirme a senha para abrir a versão atual.");
        return consultar();
    }

    private Usuario titular() {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("A configuração é exclusiva do supervisor titular.");
        return autenticado.exigirUsuario();
    }

    private static void validar(Preferencias preferencias) {
        Set<String> rotas = new HashSet<>();
        for (Grupo grupo : preferencias.grupos()) {
            if (!grupo.rotas().stream().allMatch(rotas::add)) {
                throw new BusinessException("Uma tela só pode pertencer a um grupo personalizado.");
            }
        }
        if (preferencias.atalhos().stream().anyMatch(preferencias.ocultas()::contains)) {
            throw new BusinessException("Exiba a tela no menu antes de fixar seu atalho.");
        }
    }

    private static String assinatura(UUID codigo, String sessao) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((codigo + ":" + sessao).getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
