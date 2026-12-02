package mini.system.wms.resource;

import java.math.BigDecimal;
import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.DefaultValue;
import mini.system.wms.service.DadosMestresService;
import mini.system.wms.service.DadosMestresService.Papel;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ProdutoService;
import mini.system.wms.service.UnidadeMedidaService;

@Transactional
@OperacaoArmazem
@Path("/api/catalogo")
@Produces(MediaType.APPLICATION_JSON)
public class CatalogoOperacionalResource {
    public record ProdutoPedido(Long id, String codigo, String nome, BigDecimal precoVenda) {
        @com.fasterxml.jackson.annotation.JsonProperty("valorUnitario")
        public BigDecimal valorUnitario() { return precoVenda; }
    }
    public record ProdutoRecebimento(Long id, String codigo, String nome, boolean controlaLote) {}
    public record UnidadeProduto(Long id, String sigla, String descricao) {}
    public record PedidoExpedicao(Long id, String numero, String cliente) {}

    private final ProdutoService produtos;
    private final UnidadeMedidaService unidades;
    private final PedidoRepository pedidos;
    @jakarta.inject.Inject DadosMestresService entidades;

    public CatalogoOperacionalResource(ProdutoService produtos, UnidadeMedidaService unidades, PedidoRepository pedidos) {
        this.produtos = produtos;
        this.unidades = unidades;
        this.pedidos = pedidos;
    }

    @GET @Path("/clientes")
    public List<DadosMestresService.Opcao> clientes(@QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return entidades.opcoes(Papel.CLIENTE, busca, pagina);
    }

    @GET @Path("/fornecedores")
    public List<DadosMestresService.Opcao> fornecedores(@QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return entidades.opcoes(Papel.FORNECEDOR, busca, pagina);
    }

    @GET @Path("/transportadoras")
    public List<DadosMestresService.Opcao> transportadoras(@QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return entidades.opcoes(Papel.TRANSPORTADORA, busca, pagina);
    }

    @GET
    @Path("/produtos-pedido")
    public List<ProdutoPedido> produtosPedido() {
        return produtos.listar(true).stream().map(p -> new ProdutoPedido(p.id, p.codigo, p.nome, p.precoVenda)).toList();
    }

    @GET
    @Path("/produtos-recebimento")
    public List<ProdutoRecebimento> produtosRecebimento() {
        return produtos.listar(true).stream().map(p -> new ProdutoRecebimento(p.id, p.codigo, p.nome, p.controlaLote)).toList();
    }

    @GET
    @Path("/unidades-produto")
    public List<UnidadeProduto> unidadesProduto() {
        return unidades.listar().stream().filter(u -> u.ativo)
                .map(u -> new UnidadeProduto(u.id, u.sigla, u.descricao)).toList();
    }

    @GET
    @Path("/pedidos-expedicao")
    public List<PedidoExpedicao> pedidosExpedicao() {
        return pedidos.list("status in ?1", List.of(StatusPedido.RESERVADO, StatusPedido.BAIXADO)).stream()
                .map(p -> new PedidoExpedicao(p.id, p.numero, p.cliente)).toList();
    }
}
