package mini.system.wms.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class RastreabilidadeLoteService {
    public record Lote(long id, long produtoId, String sku, String produto, String codigo, LocalDate validade,
            long fisico, long reservado, LocalDateTime bloqueadoEm, String motivo) {}
    public record Posicao(long saldoId, String endereco, long fisico, long reservado) {}
    public record Reserva(long pedidoId, String numero, String cliente, String status, long quantidade) {}
    public record Documento(long id, String tipo, String numero, String parceiro, String status,
            long quantidade, LocalDateTime ocorridoEm) {}
    public record Transferencia(long id, String origem, String destino, long quantidade, long recebida,
            LocalDateTime enviadaEm, LocalDateTime encerradaEm) {}
    public record Alteracao(boolean bloqueado, String motivo, String operador, LocalDateTime ocorridoEm) {}
    public record Decisao(@NotNull Boolean bloqueado, @NotBlank @Size(max = 160) String motivo) {}
    public record Detalhe(Lote lote, List<Posicao> posicoes, List<Reserva> reservas, List<Documento> documentos,
            List<Transferencia> transferencias, List<Alteracao> historico, boolean temMais) {}

    private static final String RESUMOS = """
            select l.id,p.id,p.codigo,p.nome,l.codigo,l.validade,coalesce(s.quantidade,0),
                coalesce(r.quantidade,0),l.bloqueado_em,l.motivo_bloqueio
            from lote_estoque l join produto p on p.id = l.produto_id
            left join lateral (select sum(sl.quantidade) quantidade from saldo_lote sl where sl.lote_id = l.id) s on true
            left join lateral (select sum(rl.quantidade) quantidade from reserva_lote rl
                join saldo_lote sl on sl.id = rl.saldo_id where sl.lote_id = l.id) r on true
            """;
    private final EntityManager em;
    private final MovimentacaoEstoqueService estoque;
    private final ArmazemAutenticado autenticado;

    public RastreabilidadeLoteService(EntityManager em, MovimentacaoEstoqueService estoque, ArmazemAutenticado autenticado) {
        this.em = em;
        this.estoque = estoque;
        this.autenticado = autenticado;
    }

    public List<Lote> listar(String sku, String codigo, boolean bloqueados, int pagina) {
        validarPagina(pagina);
        return consulta(RESUMOS + """
                where position(lower(:sku) in lower(p.codigo)) > 0 and position(lower(:codigo) in lower(l.codigo)) > 0
                    and (not :bloqueados or l.bloqueado_em is not null)
                order by l.bloqueado_em desc nulls last,l.id desc
                """).setParameter("sku", sku == null ? "" : sku.strip())
                .setParameter("codigo", codigo == null ? "" : codigo.strip()).setParameter("bloqueados", bloqueados)
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList().stream().map(RastreabilidadeLoteService::lote).toList();
    }

    public Detalhe consultar(long id, int pagina) {
        validarPagina(pagina);
        var lote = consultarLote(id);
        var usuario = autenticado.exigirUsuario();
        boolean verPedidos = PermissaoTela.PEDIDOS.permite(usuario);
        boolean verRecebimentos = PermissaoTela.RECEBIMENTOS.permite(usuario);
        var posicoes = consulta("""
                select s.id,e.codigo,s.quantidade,coalesce(sum(r.quantidade),0)
                from saldo_lote s left join endereco_estoque e on e.id = s.endereco_id
                left join reserva_lote r on r.saldo_id = s.id
                where s.lote_id = :id group by s.id,e.codigo order by e.codigo nulls first,s.id
                """).setParameter("id", id).getResultList().stream()
                .map(r -> new Posicao(numero(r[0]), (String)r[1], numero(r[2]), numero(r[3]))).toList();
        var reservas = consulta("""
                select p.id,p.numero,p.cliente,p.status,sum(r.quantidade)
                from reserva_lote r join saldo_lote s on s.id = r.saldo_id join pedido p on p.id = r.pedido_id
                where s.lote_id = :id group by p.id order by p.id desc
                """).setParameter("id", id).setFirstResult(pagina * 50).setMaxResults(51).getResultList();
        var documentos = consulta("""
                with movimentos as (
                    select m.tipo,m.documento_id,m.quantidade,m.ocorrido_em
                    from movimento_lote m join saldo_lote s on s.id = m.saldo_id
                    where s.lote_id = :id and m.tipo in ('RECEBIMENTO','ESTORNO_RECEBIMENTO','EXPEDICAO',
                        'ESTORNO_EXPEDICAO','SAIDA_PEDIDO','ESTORNO_PEDIDO')
                ), rastreio as (
                    select 'RECEBIMENTO' tipo,r.id,coalesce(r.nota_fiscal,'#' || r.id) numero,r.fornecedor parceiro,
                        r.status,sum(m.quantidade) quantidade,min(m.ocorrido_em) ocorrido_em
                    from movimentos m join recebimento r on r.id = m.documento_id
                    where m.tipo in ('RECEBIMENTO','ESTORNO_RECEBIMENTO') group by r.id
                    union all
                    select 'PEDIDO',p.id,p.numero,p.cliente,p.status,-sum(m.quantidade),min(m.ocorrido_em)
                    from movimentos m
                    left join expedicao e on e.id = m.documento_id and m.tipo in ('EXPEDICAO','ESTORNO_EXPEDICAO')
                    join pedido p on p.id = case when m.tipo in ('SAIDA_PEDIDO','ESTORNO_PEDIDO') then m.documento_id else e.pedido_id end
                    where m.tipo in ('EXPEDICAO','ESTORNO_EXPEDICAO','SAIDA_PEDIDO','ESTORNO_PEDIDO') group by p.id
                ) select tipo,id,numero,parceiro,status,quantidade,ocorrido_em from rastreio order by ocorrido_em desc,tipo,id desc
                """).setParameter("id", id).setFirstResult(pagina * 50).setMaxResults(51).getResultList();
        var transferencias = consulta("""
                select t.id,o.nome,d.nome,t.quantidade,t.recebida,t.enviada_em,t.encerrada_em
                from transferencia_estoque t join armazem o on o.id = t.origem_id join armazem d on d.id = t.destino_id
                where (t.origem_id = :unidade or t.destino_id = :unidade) and t.sku = :sku and t.codigo_lote = :codigo
                    and t.validade = :validade order by t.id desc
                """).setParameter("unidade", usuario.armazem.id).setParameter("sku", lote.sku())
                .setParameter("codigo", lote.codigo()).setParameter("validade", lote.validade())
                .setFirstResult(pagina * 50).setMaxResults(51).getResultList();
        var historico = consulta("""
                select bloqueado,motivo,operador,ocorrido_em from decisao_lote where lote_id = :id order by id desc
                """).setParameter("id", id).setFirstResult(pagina * 50).setMaxResults(51).getResultList();
        return new Detalhe(lote, posicoes, reservas.stream().limit(50)
                .map(r -> new Reserva(numero(r[0]), (String)r[1], verPedidos ? (String)r[2] : null, (String)r[3], numero(r[4]))).toList(),
                documentos.stream().limit(50).map(r -> new Documento(numero(r[1]), (String)r[0], (String)r[2],
                        ("PEDIDO".equals(r[0]) ? verPedidos : verRecebimentos) ? (String)r[3] : null,
                        (String)r[4], numero(r[5]), horario(r[6]))).toList(),
                transferencias.stream().limit(50).map(r -> new Transferencia(numero(r[0]), (String)r[1],
                        (String)r[2], numero(r[3]), numero(r[4]), horario(r[5]), horario(r[6]))).toList(),
                historico.stream().limit(50).map(r -> new Alteracao((boolean)r[0], (String)r[1], (String)r[2], horario(r[3]))).toList(),
                reservas.size() > 50 || documentos.size() > 50 || transferencias.size() > 50 || historico.size() > 50);
    }

    public Lote decidir(long id, Decisao decisao) {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("O bloqueio e a liberação exigem um supervisor.");
        estoque.lockProdutos(List.of(consultarLote(id).produtoId()));
        var lote = consultarLote(id);
        if ((lote.bloqueadoEm() != null) == decisao.bloqueado()) return lote;
        var agora = HorarioOperacional.agora();
        String motivo = decisao.motivo().strip();
        em.createNativeQuery("""
                update lote_estoque set bloqueado_em = cast(:bloqueadoEm as timestamp), motivo_bloqueio = cast(:motivo as varchar)
                where id = :id
                """).setParameter("id", id).setParameter("bloqueadoEm", decisao.bloqueado() ? agora : null)
                .setParameter("motivo", decisao.bloqueado() ? motivo : null).executeUpdate();
        em.createNativeQuery("""
                insert into decisao_lote (lote_id,bloqueado,motivo,operador,ocorrido_em)
                values (:id,:bloqueado,:motivo,:operador,:agora)
                """).setParameter("id", id).setParameter("bloqueado", decisao.bloqueado()).setParameter("motivo", motivo)
                .setParameter("operador", autenticado.exigirUsuario().login).setParameter("agora", agora).executeUpdate();
        return consultarLote(id);
    }

    Lote consultarLote(long id) {
        var r = consulta(RESUMOS + " where l.id = :id").setParameter("id", id).getSingleResultOrNull();
        if (r == null) throw new EntityNotFoundException("Lote não encontrado nesta unidade.");
        return lote(r);
    }

    private org.hibernate.query.NativeQuery<Object[]> consulta(String sql) {
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(sql, Object[].class);
    }

    private static void validarPagina(int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
    }

    private static Lote lote(Object[] r) {
        return new Lote(numero(r[0]), numero(r[1]), (String)r[2], (String)r[3], (String)r[4], LoteEstoqueService.data(r[5]),
                numero(r[6]), numero(r[7]), horario(r[8]), (String)r[9]);
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }

    private static LocalDateTime horario(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }
}
