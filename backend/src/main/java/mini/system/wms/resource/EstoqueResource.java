package mini.system.wms.resource;

import java.math.BigDecimal;
import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.api.dto.cadastroProduto.ProdutoResponse;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ProdutoService;

@Transactional
@OperacaoArmazem
@Path("/api/estoque")
@Produces(MediaType.APPLICATION_JSON)
public class EstoqueResource {
    public record Saldo(Long id, String codigo, String nome, int estoqueMinimo, int saldoFisico,
            int saldoReservado, int saldoDisponivel, BigDecimal precoVenda, BigDecimal custoMedioUnitario,
            BigDecimal valorEstoque, boolean controlaLote) {
        static Saldo from(ProdutoResponse produto) {
            return new Saldo(produto.id(), produto.codigo(), produto.nome(), produto.estoqueMinimo(), produto.saldoFisico(),
                    produto.saldoReservado(), produto.saldoDisponivel(), produto.precoVenda(),
                    produto.custoMedioUnitario(), produto.valorEstoque(), produto.controlaLote());
        }

        @com.fasterxml.jackson.annotation.JsonProperty("valorUnitario")
        public BigDecimal valorUnitario() { return precoVenda; }
    }

    private final ProdutoService produtos;

    public EstoqueResource(ProdutoService produtos) {
        this.produtos = produtos;
    }

    @GET
    public List<Saldo> listar() {
        return produtos.listar(true).stream().map(ProdutoResponse::from).map(Saldo::from).toList();
    }
}
