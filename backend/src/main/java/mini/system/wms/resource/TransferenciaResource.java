package mini.system.wms.resource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.*;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.MovimentacaoEstoqueService;
import mini.system.wms.service.LoteEstoqueService;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/transferencias")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class TransferenciaResource {
    public record Envio(@NotNull Long destinoId, @NotNull Long produtoId, @Positive int quantidade, Long saldoLoteId) {}
    public record Recebimento(@Positive int quantidade, @Size(max = 60) String codigoLote) {}
    public record Divergencia(@NotBlank @Size(max = 160) String motivo) {}
    public record Unidade(long id, String nome) {}
    public record Transferencia(long id, String origem, String destino, String sku, int quantidade, int recebida,
            boolean podeReceber, LocalDateTime enviadaEm, LocalDateTime encerradaEm, String divergencia, String codigoLote, LocalDate validade) {}
    public record Parcela(int quantidade, LocalDateTime recebidoEm, String usuario) {}

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final ProdutoRepository produtos;
    private final MovimentacaoEstoqueService estoque;
    private final OperacaoIdempotente idempotencia;
    @jakarta.inject.Inject mini.system.wms.service.ReposicaoEstoqueService reposicao;
    @jakarta.inject.Inject LoteEstoqueService lotes;

    public TransferenciaResource(EntityManager em, ArmazemAutenticado autenticado, ProdutoRepository produtos,
            MovimentacaoEstoqueService estoque, OperacaoIdempotente idempotencia) {
        this.em = em;
        this.autenticado = autenticado;
        this.produtos = produtos;
        this.estoque = estoque;
        this.idempotencia = idempotencia;
    }

    @GET
    @Path("/reposicao")
    public mini.system.wms.service.ReposicaoEstoqueService.Pagina reposicao(
            @QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return reposicao.listar(busca, pagina);
    }

    @GET
    @Path("/destinos")
    @SuppressWarnings("unchecked")
    public List<Unidade> destinos() {
        List<Object[]> rows = em.createNativeQuery("""
                select d.id, d.nome from vinculo_transferencia v join armazem d on d.id = v.destino_id
                where v.origem_id = :origem and v.ativo and d.status = 'ATIVO' order by d.nome
                """).setParameter("origem", unidade()).getResultList();
        return rows.stream().map(r -> new Unidade(numero(r[0]), (String) r[1])).toList();
    }

    @GET
    @SuppressWarnings("unchecked")
    public List<Transferencia> listar(@QueryParam("pagina") @DefaultValue("0") int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        List<Object[]> rows = em.createNativeQuery("""
                select t.id, o.nome, d.nome, t.sku, t.quantidade, t.recebida, t.destino_id = :unidade,
                    t.enviada_em, t.encerrada_em, t.divergencia, t.codigo_lote, t.validade
                from transferencia_estoque t join armazem o on o.id = t.origem_id join armazem d on d.id = t.destino_id
                order by t.id desc
                """).setParameter("unidade", unidade()).setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(r -> new Transferencia(numero(r[0]), (String) r[1], (String) r[2], (String) r[3],
                (int) numero(r[4]), (int) numero(r[5]), (boolean) r[6], horario(r[7]), horario(r[8]), (String) r[9],
                (String) r[10], LoteEstoqueService.data(r[11]))).toList();
    }

    @GET
    @Path("/{id}/recebimentos")
    @SuppressWarnings("unchecked")
    public List<Parcela> parcelas(@PathParam("id") long id) {
        List<Object[]> rows = em.createNativeQuery("""
                select quantidade, recebido_em, usuario from recebimento_transferencia
                where transferencia_id = :id order by id
                """).setParameter("id", id).getResultList();
        return rows.stream().map(r -> new Parcela((int) numero(r[0]), horario(r[1]), (String) r[2])).toList();
    }

    @POST
    public Object enviar(@NotNull @Valid Envio envio, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("transferencia-enviar", envio), () -> {
            long origem = unidade();
            if (em.createNativeQuery("""
                    select v.destino_id from vinculo_transferencia v join armazem d on d.id = v.destino_id
                    where v.origem_id = :origem and v.destino_id = :destino and v.ativo and d.status = 'ATIVO'
                    for share of v
                    """).setParameter("origem", origem).setParameter("destino", envio.destinoId()).getResultList().isEmpty()) {
                throw new AcessoNegadoException("Destino sem vínculo ativo para esta origem.");
            }
            var produto = estoque.lockProdutos(List.of(envio.produtoId())).getFirst();
            var lote = lotes.exigirSaldo(produto.id, envio.saldoLoteId(), produto.controlaLote);
            long id = numero(em.createNativeQuery("""
                    insert into transferencia_estoque (origem_id, destino_id, produto_origem_id, sku,
                        quantidade, custo_unitario, enviada_em, codigo_lote, validade)
                    values (:origem,:destino,:produto,:sku,:quantidade,cast(:custo as numeric),:agora,
                        cast(:lote as varchar), cast(:validade as date)) returning id
                    """).setParameter("origem", origem).setParameter("destino", envio.destinoId())
                    .setParameter("produto", produto.id).setParameter("sku", produto.codigo)
                    .setParameter("quantidade", envio.quantidade()).setParameter("custo", produto.custoMedioUnitario)
                    .setParameter("agora", HorarioOperacional.agora())
                    .setParameter("lote", lote == null ? null : lote.lote())
                    .setParameter("validade", lote == null ? null : lote.validade()).getSingleResult());
            if (lote == null) {
                estoque.registrarSaida(produto.id, envio.quantidade(), OrigemDocumento.TRANSFERENCIA, id,
                        Long.toString(id), "Envio entre unidades");
            } else {
                estoque.retirarLote(produto.id, lote.saldoId(), envio.quantidade(), OrigemDocumento.TRANSFERENCIA, id,
                        "Envio entre unidades");
            }
            return id;
        });
    }

    @POST
    @Path("/{id}/receber")
    public Object receber(@PathParam("id") long id, @NotNull @Valid Recebimento request,
            @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("transferencia-receber", id, request), () -> {
            var transferencia = bloquearDestino(id);
            int enviada = (int) numero(transferencia[1]);
            int recebida = (int) numero(transferencia[2]);
            if (request.quantidade() > enviada - recebida) throw new ConflictException("Quantidade maior que o saldo em trânsito.");
            var produto = produtos.findByCodigo((String) transferencia[0]).filter(p -> p.ativo)
                    .orElseThrow(() -> new ConflictException("Cadastre ou ative no destino o SKU " + transferencia[0] + "."));
            LocalDateTime agora = HorarioOperacional.agora();
            String codigoLote = (String) transferencia[5];
            if (!java.util.Objects.equals(codigoLote, LoteEstoqueService.normalizar(request.codigoLote()))) {
                throw new ConflictException("Confirme o código do lote enviado para receber a transferência.");
            }
            estoque.receberTransferencia(produto.id, request.quantidade(), (BigDecimal) transferencia[3], id,
                    codigoLote, LoteEstoqueService.data(transferencia[6]));
            em.createNativeQuery("""
                    update transferencia_estoque set recebida = recebida + :quantidade,
                    encerrada_em = case when recebida + :quantidade = quantidade then cast(:agora as timestamp) else null end
                    where id = :id
                    """).setParameter("quantidade", request.quantidade()).setParameter("agora", agora)
                    .setParameter("id", id).executeUpdate();
            em.createNativeQuery("""
                    insert into recebimento_transferencia (transferencia_id, quantidade, recebido_em, usuario)
                    values (:id,:quantidade,:agora,:usuario)
                    """).setParameter("id", id).setParameter("quantidade", request.quantidade())
                    .setParameter("agora", agora).setParameter("usuario", autenticado.exigirUsuario().login).executeUpdate();
            return recebida + request.quantidade();
        });
    }

    @POST
    @Path("/{id}/encerrar-divergencia")
    public void encerrar(@PathParam("id") long id, @NotNull @Valid Divergencia request) {
        if (autenticado.exigirUsuario().perfil != PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("Somente o supervisor do destino pode encerrar divergências.");
        }
        bloquearDestino(id);
        em.createNativeQuery("""
                update transferencia_estoque set encerrada_em = :agora, divergencia = :motivo where id = :id
                """).setParameter("agora", HorarioOperacional.agora()).setParameter("motivo", request.motivo().strip())
                .setParameter("id", id).executeUpdate();
    }

    private Object[] bloquearDestino(long id) {
        var registro = (Object[]) em.createNativeQuery("""
                select sku, quantidade, recebida, custo_unitario, encerrada_em, codigo_lote, validade
                from transferencia_estoque where id = :id and destino_id = :unidade for update
                """).setParameter("id", id).setParameter("unidade", unidade()).getSingleResultOrNull();
        if (registro == null) throw new EntityNotFoundException("Transferência recebível não encontrada nesta unidade.");
        if (registro[4] != null) throw new ConflictException("A transferência já foi encerrada.");
        return registro;
    }

    private long unidade() { return autenticado.exigirUsuario().armazem.id; }
    private static long numero(Object valor) { return ((Number) valor).longValue(); }
    private static LocalDateTime horario(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }
}