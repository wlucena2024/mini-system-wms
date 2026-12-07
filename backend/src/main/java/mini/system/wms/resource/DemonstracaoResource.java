package mini.system.wms.resource;

import java.math.BigDecimal;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest;
import mini.system.wms.api.dto.cadastroUnidade.CadastroUnidadeRequest;
import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ArmazenagemService;
import mini.system.wms.service.EnderecamentoService;
import mini.system.wms.service.PedidoService;
import mini.system.wms.service.ProdutoService;
import mini.system.wms.service.RecebimentoService;
import mini.system.wms.service.UnidadeMedidaService;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/demonstracao")
@Produces(MediaType.APPLICATION_JSON)
public class DemonstracaoResource {
    private static final String EAN = "2000000000015";
    private static final String POSICAO = "DEMO-A-01";
    public record Cenario(long recebimentoId, String nota, String recebimentoStatus, long pedidoId, String pedido,
            String pedidoStatus, Long expedicaoId, Long cargaId, String cargaEstado, String ean, String etiquetaEndereco,
            String endereco) {}
    public record Painel(Cenario cenario, boolean podePreparar) {}

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final UnidadeMedidaService unidades;
    private final ProdutoService produtos;
    private final RecebimentoService recebimentos;
    private final EnderecamentoService enderecos;
    private final ArmazenagemService armazenagem;
    private final PedidoService pedidos;

    public DemonstracaoResource(EntityManager em, ArmazemAutenticado autenticado, UnidadeMedidaService unidades,
            ProdutoService produtos, RecebimentoService recebimentos, EnderecamentoService enderecos,
            ArmazenagemService armazenagem, PedidoService pedidos) {
        this.em = em;
        this.autenticado = autenticado;
        this.unidades = unidades;
        this.produtos = produtos;
        this.recebimentos = recebimentos;
        this.enderecos = enderecos;
        this.armazenagem = armazenagem;
        this.pedidos = pedidos;
    }

    @GET
    public Painel consultar() {
        var unidade = unidadeDemo();
        var r = (Object[]) em.createNativeQuery("""
                select d.recebimento_id, r.nota_fiscal, r.status, d.pedido_id, p.numero, p.status,
                    e.id, c.id, c.estado, d.endereco_id
                from demonstracao_cenario d join recebimento r on r.id = d.recebimento_id
                join pedido p on p.id = d.pedido_id
                left join lateral (
                    select id from expedicao where pedido_id = p.id and status <> 'CANCELADO'
                    order by id desc limit 1
                ) e on true
                left join carga_expedicao x on x.expedicao_id = e.id
                left join carga_transporte c on c.id = x.carga_id
                where d.armazem_id = :unidade
                """).setParameter("unidade", unidade).getSingleResultOrNull();
        return new Painel(r == null ? null : new Cenario(numero(r[0]), (String) r[1], (String) r[2], numero(r[3]),
                (String) r[4], (String) r[5], numero(r[6]), numero(r[7]), (String) r[8], EAN,
                "E" + numero(r[9]), POSICAO), autenticado.ehSupervisor());
    }

    @POST @Path("/cenario")
    public Painel preparar() {
        long unidade = unidadeDemo();
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("O supervisor titular prepara o cenário.");
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:chave, 0))")
                .setParameter("chave", "pontewms:demo:" + unidade).getSingleResult();
        var atual = consultar();
        if (atual.cenario() != null) return atual;

        var medida = unidades.criar(new CadastroUnidadeRequest("DEMO-UN", "Unidade de demonstração", true));
        var produto = produtos.criar(new CadastroProdutoRequest("DEMO-CX", "Caixa organizadora de demonstração",
                "Produto fictício para o roteiro do PonteWMS", medida.id, 5, new BigDecimal("29.90"), EAN, List.of()));
        var endereco = enderecos.cadastrar(new EnderecamentoService.Cadastro(POSICAO));

        int quantidadeInicial = 12;
        long entradaInicial = nota(produto.id, "DEMO-ENTRADA-01", quantidadeInicial);
        for (int i = 0; i < quantidadeInicial; i++) {
            recebimentos.conferir(entradaInicial, EAN, 1);
        }
        recebimentos.concluirColetor(entradaInicial);
        long tarefa = numero(em.createNativeQuery("""
                select id from tarefa_armazenagem where recebimento_id = :recebimento and produto_id = :produto
                """).setParameter("recebimento", entradaInicial).setParameter("produto", produto.id).getSingleResult());
        armazenagem.atribuir(tarefa, endereco.id());
        armazenagem.concluir(tarefa, "E" + endereco.id());

        long recebimento = nota(produto.id, "DEMO-ENTRADA-02", 6);
        var pedido = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Cliente Fictício", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 3))));
        em.createNativeQuery("""
                insert into demonstracao_cenario (armazem_id, recebimento_id, pedido_id, produto_id, endereco_id)
                values (:unidade, :recebimento, :pedido, :produto, :endereco)
                """).setParameter("unidade", unidade).setParameter("recebimento", recebimento)
                .setParameter("pedido", pedido.id).setParameter("produto", produto.id)
                .setParameter("endereco", endereco.id()).executeUpdate();
        return consultar();
    }

    private long nota(long produto, String numero, int quantidade) {
        return recebimentos.criar(new CadastroRecebimentoRequest("Fornecedor Fictício", HorarioOperacional.hoje(),
                List.of(new CadastroRecebimentoRequest.ItemRequest(produto, quantidade, new BigDecimal("12.50"))), numero)).id;
    }

    private long unidadeDemo() {
        var unidade = autenticado.exigirUsuario().armazem;
        if (!unidade.demonstracao) throw new AcessoNegadoException("Este roteiro é exclusivo da unidade de demonstração.");
        return unidade.id;
    }

    private static Long numero(Object valor) {
        return valor == null ? null : ((Number) valor).longValue();
    }
}
