package mini.system.wms.resource;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mini.system.wms.integracao.IntegracaoTipos.Escopo.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.transaction.Transactional;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.api.dto.cadastroProduto.ProdutoResponse;
import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.api.dto.expedicao.ExpedicaoResponse;
import mini.system.wms.api.dto.expedicao.FaturamentoRequest;
import mini.system.wms.api.dto.movimentacao.MovimentacaoResponse;
import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.pedido.PedidoResponse;
import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.api.dto.recebimento.RecebimentoResponse;
import mini.system.wms.entity.enums.CanalPedido;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.integracao.IntegracaoRequisicao;
import mini.system.wms.integracao.IntegracaoTipos.Escopo;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ExpedicaoService;
import mini.system.wms.service.DadosMestresService;
import mini.system.wms.service.CargaOperacaoService;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.service.PedidoService;
import mini.system.wms.service.RecebimentoService;
import mini.system.wms.service.PrevisaoRecebimentoService;

@Path("/api/integracao/v1")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@OperacaoArmazem
@Transactional
@Tag(name = "Integração v1")
public class IntegracaoApiResource {
    public record Item(@Positive Long produtoId, @Size(max = 100) String codigoProduto, @Positive int quantidade,
            @PositiveOrZero @Digits(integer = 12, fraction = 6) BigDecimal custoUnitario,
            @Size(max = 60) String codigoLote, LocalDate validade) {}
    public record PedidoEntrada(@NotNull TipoPedido tipo, @Size(max = 255) String cliente, @Positive Long clienteId,
            @Size(max = 255) String plataforma, @Size(max = 255) String numeroExterno,
            CanalPedido canalOperacional, @NotEmpty @Size(max = 500) List<@NotNull @Valid Item> itens) {}
    public record RecebimentoEntrada(@Size(max = 255) String fornecedor, @Positive Long fornecedorId, LocalDate data, @Size(max = 60) String notaFiscal, @Positive Long previsaoId,
            @NotEmpty @Size(max = 500) List<@NotNull @Valid Item> itens) {}
    public record ItemPrevisto(@Positive Long produtoId, @Size(max = 100) String codigoProduto, @Positive int quantidade) {}
    public record PrevisaoEntrada(@NotNull @Positive Long fornecedorId, @NotBlank @Size(max = 100) String referencia,
            @NotNull LocalDate previstaPara, @NotEmpty @Size(max = 200) List<@NotNull @Valid ItemPrevisto> itens) {}
    public record Contagem(@Positive Long produtoId, @Size(max = 100) String codigoProduto,
            @NotNull @PositiveOrZero Integer quantidade, @NotBlank @Size(max = 160) String motivo) {}

    @Context UriInfo uri;
    @jakarta.inject.Inject DadosMestresService entidades;
    @jakarta.inject.Inject PrevisaoRecebimentoService previsoes;
    @jakarta.inject.Inject CargaOperacaoService cargas;
    private final IntegracaoRequisicao requisicao;
    private final OperacaoIdempotente idempotencia;
    private final ObjectMapper json;
    private final Validator validator;
    private final ProdutoRepository produtos;
    private final PedidoService pedidos;
    private final RecebimentoService recebimentos;
    private final ExpedicaoService expedicoes;
    private final ExpedicaoRepository expedicoesPorPedido;
    private final InventarioResource inventario;
    private final MovimentacaoResource movimentacoes;

    public IntegracaoApiResource(IntegracaoRequisicao requisicao, OperacaoIdempotente idempotencia, ObjectMapper json,
            Validator validator, ProdutoRepository produtos, PedidoService pedidos, RecebimentoService recebimentos,
            ExpedicaoService expedicoes, ExpedicaoRepository expedicoesPorPedido,
            InventarioResource inventario, MovimentacaoResource movimentacoes) {
        this.requisicao = requisicao;
        this.idempotencia = idempotencia;
        this.json = json;
        this.validator = validator;
        this.produtos = produtos;
        this.pedidos = pedidos;
        this.recebimentos = recebimentos;
        this.expedicoes = expedicoes;
        this.expedicoesPorPedido = expedicoesPorPedido;
        this.inventario = inventario;
        this.movimentacoes = movimentacoes;
    }

    @GET @Path("/dados-mestres")
    public List<DadosMestresService.Entidade> listarEntidades(@QueryParam("papel") DadosMestresService.Papel papel,
            @QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        requisicao.registrar("CONSULTA_DADOS_MESTRES", null, DADOS_MESTRES_LEITURA);
        return entidades.listar(papel, busca, pagina);
    }

    @GET @Path("/dados-mestres/{id}")
    public DadosMestresService.Entidade consultarEntidade(@PathParam("id") long id) {
        requisicao.registrar("CONSULTA_ENTIDADE", null, DADOS_MESTRES_LEITURA);
        return entidades.consultar(id);
    }

    @POST @Path("/dados-mestres")
    public Response criarEntidade(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("ENTIDADE_CRIADA", DADOS_MESTRES_ESCRITA, chave, corpo, 201,
                () -> entidades.salvar(null, interpretar(corpo, DadosMestresService.Cadastro.class)));
    }

    @PUT @Path("/dados-mestres/{id}")
    public Response editarEntidade(@PathParam("id") long id, @HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("ENTIDADE_EDITADA", DADOS_MESTRES_ESCRITA, chave, corpo, 200,
                () -> entidades.salvar(id, interpretar(corpo, DadosMestresService.Cadastro.class)));
    }

    @POST @Path("/pedidos")
    public Response criarPedido(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("PEDIDO_CRIADO", PEDIDOS, chave, corpo, 201, () -> {
            var dados = interpretar(corpo, PedidoEntrada.class);
            var itens = dados.itens().stream().map(item -> new CadastroPedidoRequest.ItemRequest(
                    produtoId(item.produtoId(), item.codigoProduto()), item.quantidade())).toList();
            return PedidoResponse.from(pedidos.criar(new CadastroPedidoRequest(dados.tipo(), dados.cliente(),
                    dados.plataforma(), dados.numeroExterno(), itens, dados.canalOperacional(), dados.clienteId())));
        });
    }

    @GET @Path("/pedidos/{id}")
    public PedidoResponse consultarPedido(@PathParam("id") Long id) {
        requisicao.registrar("CONSULTA_PEDIDO", null, PEDIDOS);
        return PedidoResponse.from(pedidos.get(id));
    }

    @GET @Path("/pedidos/{id}/expedicao")
    public ExpedicaoResponse consultarExpedicaoDoPedido(@PathParam("id") Long id) {
        requisicao.registrar("CONSULTA_EXPEDICAO", null, EXPEDICAO);
        return expedicoesPorPedido.findByPedidoId(id).map(ExpedicaoResponse::from)
                .orElseThrow(() -> new EntityNotFoundException("Expedição não encontrada para este pedido."));
    }

    @POST @Path("/pedidos/{id}/confirmar") @Consumes(MediaType.WILDCARD)
    public Response confirmarPedido(@PathParam("id") Long id, @HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("PEDIDO_CONFIRMADO", PEDIDOS, chave, corpo, 200,
                () -> PedidoResponse.from(pedidos.confirmarIntegracao(id)));
    }

    @GET @Path("/recebimentos/previsoes")
    public List<PrevisaoRecebimentoService.Resumo> listarPrevisoes(@QueryParam("busca") String busca,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        requisicao.registrar("CONSULTA_PREVISOES_RECEBIMENTO", null, RECEBIMENTOS);
        return previsoes.listar(busca, pagina);
    }

    @GET @Path("/recebimentos/previsoes/{id}")
    public PrevisaoRecebimentoService.Detalhe consultarPrevisao(@PathParam("id") long id) {
        requisicao.registrar("CONSULTA_PREVISAO_RECEBIMENTO", null, RECEBIMENTOS);
        return previsoes.consultar(id);
    }

    @POST @Path("/recebimentos/previsoes")
    public Response criarPrevisao(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("PREVISAO_RECEBIMENTO_CRIADA", RECEBIMENTOS, chave, corpo, 201, () -> {
            var dados = interpretar(corpo, PrevisaoEntrada.class);
            var itens = dados.itens().stream().map(i -> new PrevisaoRecebimentoService.Item(
                    produtoId(i.produtoId(), i.codigoProduto()), i.quantidade())).toList();
            return previsoes.criar(new PrevisaoRecebimentoService.Cadastro(dados.fornecedorId(), dados.referencia(),
                    dados.previstaPara(), itens));
        });
    }

    @POST @Path("/recebimentos")
    public Response criarRecebimento(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("RECEBIMENTO_CRIADO", RECEBIMENTOS, chave, corpo, 201, () -> {
            var dados = interpretar(corpo, RecebimentoEntrada.class);
            var itens = dados.itens().stream().map(item -> new CadastroRecebimentoRequest.ItemRequest(
                    produtoId(item.produtoId(), item.codigoProduto()), item.quantidade(), item.custoUnitario(),
                    item.codigoLote(), item.validade())).toList();
            return RecebimentoResponse.from(recebimentos.criar(new CadastroRecebimentoRequest(
                    dados.fornecedor(), dados.data(), itens, dados.notaFiscal(), dados.fornecedorId(), dados.previsaoId())));
        });
    }

    @GET @Path("/recebimentos/{id}")
    public RecebimentoResponse consultarRecebimento(@PathParam("id") Long id) {
        requisicao.registrar("CONSULTA_RECEBIMENTO", null, RECEBIMENTOS);
        return RecebimentoResponse.from(recebimentos.get(id));
    }

    @POST @Path("/recebimentos/{id}/confirmar") @Consumes(MediaType.WILDCARD)
    public Response confirmarRecebimento(@PathParam("id") Long id, @HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("RECEBIMENTO_CONFIRMADO", RECEBIMENTOS, chave, corpo, 200,
                () -> RecebimentoResponse.from(recebimentos.confirmar(id)));
    }

    @GET @Path("/estoque")
    public List<EstoqueResource.Saldo> consultarEstoque(@QueryParam("codigoProduto") String codigo,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        requisicao.registrar("CONSULTA_ESTOQUE", null, ESTOQUE_LEITURA);
        if (pagina < 0 || pagina > 100_000) throw new BusinessException("Página inválida.");
        var consulta = codigo == null || codigo.isBlank() ? produtos.find("order by id")
                : produtos.find("codigo = ?1 order by id", codigo.strip());
        return consulta.page(pagina, 100).list().stream()
                .map(ProdutoResponse::from).map(EstoqueResource.Saldo::from).toList();
    }

    @GET @Path("/movimentacoes")
    public List<MovimentacaoResponse> consultarMovimentacoes(@QueryParam("tipo") TipoMovimentacao tipo,
            @QueryParam("produtoId") Long produtoId, @QueryParam("transacaoId") UUID transacaoId,
            @QueryParam("inicio") LocalDate inicio, @QueryParam("fim") LocalDate fim,
            @QueryParam("origemTipo") OrigemDocumento origem, @QueryParam("documento") String documento,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        requisicao.registrar("CONSULTA_MOVIMENTACOES", null, ESTOQUE_LEITURA);
        return movimentacoes.listar(tipo, produtoId, transacaoId, inicio, fim, origem, documento, pagina);
    }

    @GET @Path("/inventarios")
    public List<InventarioResource.Registro> consultarInventario(@QueryParam("pagina") @DefaultValue("0") int pagina) {
        requisicao.registrar("CONSULTA_INVENTARIO", null, ESTOQUE_LEITURA);
        return inventario.listar(pagina);
    }

    @POST @Path("/inventarios")
    public Response contar(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("INVENTARIO_CONTADO", ESTOQUE_AJUSTE, chave, corpo, 201, () -> contar(corpo));
    }

    @POST @Path("/inventarios/{id}/aprovar") @Consumes(MediaType.WILDCARD)
    public Response aprovar(@PathParam("id") Long id, @HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("ESTOQUE_AJUSTADO", ESTOQUE_AJUSTE, chave, corpo, 200,
                () -> inventario.aprovarComo(id, requisicao.acesso().ator()));
    }

    @POST @Path("/ajustes-estoque")
    public Response ajustar(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("ESTOQUE_AJUSTADO", ESTOQUE_AJUSTE, chave, corpo, 201,
                () -> inventario.aprovarComo(contar(corpo).id(), requisicao.acesso().ator()));
    }

    @POST @Path("/expedicoes")
    public Response criarExpedicao(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("EXPEDICAO_CRIADA", EXPEDICAO, chave, corpo, 201,
                () -> ExpedicaoResponse.from(expedicoes.criar(interpretar(corpo, CadastroExpedicaoRequest.class))));
    }

    @GET @Path("/expedicoes/{id}")
    public ExpedicaoResponse consultarExpedicao(@PathParam("id") Long id) {
        requisicao.registrar("CONSULTA_EXPEDICAO", null, EXPEDICAO);
        return ExpedicaoResponse.from(expedicoes.get(id));
    }

    @POST @Path("/expedicoes/{id}/faturamento")
    public Response faturar(@PathParam("id") Long id, @HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("FATURAMENTO_REGISTRADO", FATURAMENTO, chave, corpo, 200,
                () -> ExpedicaoResponse.from(expedicoes.faturar(id, interpretar(corpo, FaturamentoRequest.class))));
    }

    @POST @Path("/expedicoes/{id}/confirmar") @Consumes(MediaType.WILDCARD)
    public Response confirmarExpedicao(@PathParam("id") Long id, @HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("EXPEDICAO_CONFIRMADA", EXPEDICAO, chave, corpo, 200,
                () -> ExpedicaoResponse.from(expedicoes.expedir(id)));
    }

    private InventarioResource.Registro contar(String corpo) {
        var dados = interpretar(corpo, Contagem.class);
        return inventario.contar(new InventarioResource.Contagem(
                produtoId(dados.produtoId(), dados.codigoProduto()), dados.quantidade(), dados.motivo()));
    }

    @POST @Path("/rastreamento/eventos")
    public Response registrarRastreio(@HeaderParam("Idempotency-Key") String chave, String corpo) {
        return escrever("RASTREIO_TRANSPORTADORA", RASTREIO, chave, corpo, 200, () -> {
            var credencial = requisicao.acesso();
            var evento = interpretar(corpo, CargaOperacaoService.EventoTransportadora.class);
            return cargas.registrarTransportadora(credencial.transportadoraId(), credencial.ator(), evento);
        });
    }

    private Long produtoId(Long id, String sku) {
        if (id != null && sku != null && !sku.isBlank()) throw new BusinessException("Informe produtoId ou codigoProduto.");
        if (id != null) return id;
        if (sku == null || sku.isBlank()) throw new BusinessException("Informe produtoId ou codigoProduto.");
        return produtos.findByCodigo(sku.strip()).orElseThrow(
                () -> new EntityNotFoundException("Produto não encontrado para o código informado.")).id;
    }

    private Response escrever(String evento, Escopo escopo, String chave, String corpo, int status, Supplier<Object> acao) {
        requisicao.registrar(evento, corpo, escopo);
        if (corpo != null && corpo.getBytes(UTF_8).length > 131_072) {
            throw new WebApplicationException("Payload excede 128 KiB.", 413);
        }
        UUID original;
        try {
            if (chave == null || chave.length() != 36) throw new IllegalArgumentException();
            original = UUID.fromString(chave);
        } catch (IllegalArgumentException invalida) {
            throw new BusinessException("Envie uma UUID válida no cabeçalho Idempotency-Key.");
        }
        UUID isolada = UUID.nameUUIDFromBytes(("integracao-v1:" + requisicao.acesso().id() + ":" + original).getBytes(UTF_8));
        Object retorno = idempotencia.executar(isolada, List.of(uri.getPath(), corpo == null ? "" : corpo.strip()), acao);
        return Response.status(status).entity(retorno).build();
    }

    private <T> T interpretar(String corpo, Class<T> classe) {
        try {
            if (corpo == null || corpo.isBlank()) throw new BusinessException("Informe o payload em JSON.");
            T dados = json.readerFor(classe).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(corpo);
            if (dados == null) throw new BusinessException("Informe o payload em JSON.");
            var violacoes = validator.validate(dados);
            if (!violacoes.isEmpty()) throw new ConstraintViolationException(violacoes);
            return dados;
        } catch (JsonProcessingException invalido) {
            throw new BusinessException("Payload inválido para esta operação.");
        }
    }
}
