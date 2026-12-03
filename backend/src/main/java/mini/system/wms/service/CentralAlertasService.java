package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class CentralAlertasService {
    public enum Tipo { ESTOQUE_BAIXO, PEDIDO_ATRASADO, DIVERGENCIA_SEPARACAO, DIVERGENCIA_INVENTARIO, RECEBIMENTO_ATRASADO, DIVERGENCIA_RECEBIMENTO, VALIDADE_LOTE, BLOQUEIO_LOTE }
    public enum Estado { ABERTOS, CRITICOS, ATENCAO, RESOLVIDOS }

    public record Resumo(long abertos, long criticos, long atencao, long resolvidos, long naoLidos) {}
    public record Alerta(long id, Tipo tipo, long destinoId, String titulo, String detalhe, boolean critico,
            LocalDateTime abertoEm, LocalDateTime resolvidoEm, boolean lido) {}
    public record Pagina(List<Alerta> alertas, boolean temMais) {}

    private static final int POR_PAGINA = 25;

    private static final String FILA_VISIVEL = """
            from alerta_operacional a
            left join alerta_operacional_leitura l on l.armazem_id = a.armazem_id and l.alerta_id = a.id
                and l.usuario_id = :usuario
            where a.armazem_id = :unidade
                and (a.tipo = 'ESTOQUE_BAIXO' or (a.tipo = 'PEDIDO_ATRASADO' and :pedidos)
                     or (a.tipo = 'DIVERGENCIA_SEPARACAO' and :expedicao)
                     or (a.tipo in ('DIVERGENCIA_INVENTARIO', 'VALIDADE_LOTE', 'BLOQUEIO_LOTE') and :estoque)
                     or (a.tipo in ('RECEBIMENTO_ATRASADO', 'DIVERGENCIA_RECEBIMENTO') and :recebimentos))
            """;

    private static final String SINCRONIZAR = """
            with candidatos (tipo, referencia_id, destino_id, titulo, detalhe, critico, aberto_em) as materialized (
                select 'ESTOQUE_BAIXO', p.id, p.id, p.codigo || ' · ' || p.nome,
                    case when p.saldofisico = p.saldoreservado then 'Sem saldo disponível. ' else '' end ||
                    'Disponível: ' || (p.saldofisico - p.saldoreservado) || ' · Mínimo: ' || p.estoqueminimo,
                    p.saldofisico = p.saldoreservado, cast(:agora as timestamp)
                from produto p where p.armazem_id = :unidade and :alertarEstoque and p.ativo
                    and p.saldofisico - p.saldoreservado <= p.estoqueminimo

                union all
                select 'PEDIDO_ATRASADO', p.id, p.id, 'Pedido ' || p.numero,
                    'Prazo de expedição vencido em ' || to_char(p.data + cast(:prazo as integer), 'DD/MM/YYYY') || '.',
                    true, cast(p.data + cast(:prazo as integer) + 1 as timestamp)
                from pedido p where p.armazem_id = :unidade and (%s)
                    and p.data < cast(:hoje as date) - cast(:prazo as integer)

                union all
                select 'DIVERGENCIA_SEPARACAO', d.id, p.id, 'Pedido ' || p.numero,
                    'Aguardando decisão do supervisor. ' || d.motivo, true, d.registrada_em
                from divergencia_separacao d join pedido p on p.id = d.pedido_id
                where d.armazem_id = :unidade and d.decisao is null and p.status in ('RESERVADO', 'BAIXADO')

                union all
                select 'DIVERGENCIA_INVENTARIO', i.id, i.id, p.codigo || ' · ' || p.nome,
                    'Aguardando aprovação. Saldo anterior: ' || i.saldoanterior || ' · Contado: ' || i.quantidadecontada,
                    false, i.contadoem
                from inventario i join produto p on p.id = i.produto_id
                where i.armazem_id = :unidade and i.aprovadoem is null and i.canceladoem is null
                    and i.saldoanterior <> i.quantidadecontada

                union all
                select a.tipo, p.id, p.id, 'Previsão ' || p.referencia || ' · ' || p.fornecedor,
                    a.detalhe, a.critico, a.aberto_em
                from previsao_recebimento p join previsao_recebimento_totais s
                    on s.armazem_id = p.armazem_id and s.previsao_id = p.id
                cross join lateral (values
                    ('RECEBIMENTO_ATRASADO', s.pendente > 0 and p.prevista_para < cast(:hoje as date),
                        'Unidades pendentes: ' || s.pendente || ' · Previsto para ' || to_char(p.prevista_para, 'DD/MM/YYYY'),
                        true, cast(p.prevista_para + 1 as timestamp)),
                    ('DIVERGENCIA_RECEBIMENTO', s.excedente > 0, 'Unidades excedentes ou fora da previsão: ' || s.excedente,
                        false, cast(:agora as timestamp))
                ) a(tipo, abrir, detalhe, critico, aberto_em)
                where p.armazem_id = :unidade and p.decisao is null and a.abrir

                union all
                select 'VALIDADE_LOTE', s.id, s.id, p.codigo || ' · Lote ' || l.codigo,
                    case when l.validade < cast(:hoje as date) then 'Vencido em ' else 'Validade em ' end ||
                    to_char(l.validade, 'DD/MM/YYYY') || ' · Quantidade: ' || s.quantidade ||
                    ' · Posição: ' || coalesce(e.codigo,'Sem endereço'),
                    l.validade < cast(:hoje as date),
                    cast(:agora as timestamp)
                from saldo_lote s join lote_estoque l on l.id = s.lote_id
                join produto p on p.id = l.produto_id left join endereco_estoque e on e.id = s.endereco_id
                where s.armazem_id = :unidade and s.quantidade > 0 and l.validade <= cast(:hoje as date) + 30
                union all
                select 'BLOQUEIO_LOTE', l.id, l.id, p.codigo || ' · Lote ' || l.codigo,
                    l.motivo_bloqueio || ' · Unidades reservadas: ' || coalesce((
                        select sum(r.quantidade) from reserva_lote r join saldo_lote s on s.id = r.saldo_id
                        where s.lote_id = l.id), 0), true, l.bloqueado_em
                from lote_estoque l join produto p on p.id = l.produto_id
                where l.armazem_id = :unidade and l.bloqueado_em is not null
            ), encerrados as (
                update alerta_operacional a set resolvido_em = greatest(a.aberto_em, coalesce(
                    case a.tipo
                        when 'DIVERGENCIA_SEPARACAO' then
                            (select d.decidida_em from divergencia_separacao d where d.id = a.referencia_id)
                        when 'DIVERGENCIA_INVENTARIO' then
                            (select coalesce(i.aprovadoem, i.canceladoem) from inventario i where i.id = a.referencia_id)
                    end, cast(:agora as timestamp)))
                where a.armazem_id = :unidade and a.resolvido_em is null
                    and not exists (select 1 from candidatos c where c.tipo = a.tipo and c.referencia_id = a.referencia_id)
            )
            insert into alerta_operacional as a (armazem_id, tipo, referencia_id, destino_id, titulo, detalhe, critico, aberto_em)
            select :unidade, c.tipo, c.referencia_id, c.destino_id, c.titulo, c.detalhe, c.critico, c.aberto_em
            from candidatos c
            on conflict (armazem_id, tipo, referencia_id) where resolvido_em is null
            do update set titulo = excluded.titulo, detalhe = excluded.detalhe, critico = excluded.critico
            where (a.titulo, a.detalhe, a.critico) is distinct from (excluded.titulo, excluded.detalhe, excluded.critico)
            """.formatted(PedidoRepository.SQL_PEDIDO_ABERTO);

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final EstrategiaService estrategias;

    public CentralAlertasService(EntityManager em, ArmazemAutenticado autenticado, EstrategiaService estrategias) {
        this.em = em;
        this.autenticado = autenticado;
        this.estrategias = estrategias;
    }

    public Resumo resumo() {
        Usuario usuario = autenticado.exigirUsuario();
        atualizar(usuario);
        Object[] row = (Object[]) visiveis("""
                select count(*) filter (where a.resolvido_em is null),
                    count(*) filter (where a.resolvido_em is null and a.critico),
                    count(*) filter (where a.resolvido_em is null and not a.critico),
                    count(*) filter (where a.resolvido_em is not null),
                    count(*) filter (where a.resolvido_em is null and l.alerta_id is null)
                """, "", usuario).getSingleResult();
        return new Resumo(numero(row[0]), numero(row[1]), numero(row[2]), numero(row[3]), numero(row[4]));
    }

    @SuppressWarnings("unchecked")
    public Pagina listar(Estado estado, Tipo tipo, int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / POR_PAGINA) {
            throw new BusinessException("Página de alertas inválida.");
        }
        Usuario usuario = autenticado.exigirUsuario();
        atualizar(usuario);
        String filtro = switch (estado) {
            case ABERTOS -> " and a.resolvido_em is null";
            case CRITICOS -> " and a.resolvido_em is null and a.critico";
            case ATENCAO -> " and a.resolvido_em is null and not a.critico";
            case RESOLVIDOS -> " and a.resolvido_em is not null";
        };
        String ordem = estado == Estado.RESOLVIDOS ? " order by a.resolvido_em desc, a.id desc"
                : " order by a.critico desc, a.aberto_em, a.id";
        List<Object[]> rows = visiveis("""
                select a.id, a.tipo, a.destino_id, a.titulo, a.detalhe, a.critico, a.aberto_em, a.resolvido_em,
                    l.alerta_id is not null
                """, filtro + " and (:tipo = '' or a.tipo = :tipo)" + ordem, usuario)
                .setParameter("tipo", tipo == null ? "" : tipo.name())
                .setFirstResult(pagina * POR_PAGINA).setMaxResults(POR_PAGINA + 1).getResultList();
        return new Pagina(rows.stream().limit(POR_PAGINA).map(row -> new Alerta(numero(row[0]),
                Tipo.valueOf((String) row[1]), numero(row[2]), (String) row[3], (String) row[4],
                (boolean) row[5], dataHora(row[6]), dataHora(row[7]), (boolean) row[8])).toList(), rows.size() > POR_PAGINA);
    }

    public void marcarLido(long id) {
        Usuario usuario = autenticado.exigirUsuario();
        if (visiveis("select a.id ", " and a.id = :id", usuario).setParameter("id", id).getResultList().isEmpty()) {
            throw new EntityNotFoundException("Alerta não encontrado.");
        }
        em.createNativeQuery("""
                insert into alerta_operacional_leitura (armazem_id, alerta_id, usuario_id, lido_em)
                values (:unidade, :id, :usuario, :agora) on conflict do nothing
                """).setParameter("unidade", usuario.armazem.id).setParameter("id", id)
                .setParameter("usuario", usuario.id).setParameter("agora", HorarioOperacional.agora()).executeUpdate();
    }

    private Query visiveis(String selecao, String filtro, Usuario usuario) {
        return em.createNativeQuery(selecao + FILA_VISIVEL + filtro)
                .setParameter("usuario", usuario.id).setParameter("unidade", usuario.armazem.id)
                .setParameter("pedidos", PermissaoTela.PEDIDOS.permite(usuario))
                .setParameter("expedicao", PermissaoTela.EXPEDICOES.permite(usuario))
                .setParameter("estoque", PermissaoTela.ESTOQUE.permite(usuario))
                .setParameter("recebimentos", PermissaoTela.RECEBIMENTOS.permite(usuario));
    }

    private void atualizar(Usuario usuario) {
        // A mesma unidade pode ter vários usuários consultando a central simultaneamente.
        int reservado = em.createNativeQuery("""
                insert into alerta_operacional_atualizacao as controle (armazem_id, atualizado_em)
                values (:unidade, clock_timestamp())
                on conflict (armazem_id) do update set atualizado_em = clock_timestamp()
                where controle.atualizado_em < clock_timestamp() - interval '10 seconds'
                """).setParameter("unidade", usuario.armazem.id).executeUpdate();
        if (reservado == 0) return;

        LocalDateTime agora = HorarioOperacional.agora();
        em.createNativeQuery(SINCRONIZAR).setParameter("unidade", usuario.armazem.id)
                .setParameter("alertarEstoque", estrategias.getEstoque().alertaBaixoEstoqueAtivo)
                .setParameter("prazo", estrategias.getPedido().prazoExpedicaoDashboard)
                .setParameter("hoje", agora.toLocalDate()).setParameter("agora", agora).executeUpdate();
    }

    private static long numero(Object valor) {
        return ((Number) valor).longValue();
    }

    private static LocalDateTime dataHora(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }
}