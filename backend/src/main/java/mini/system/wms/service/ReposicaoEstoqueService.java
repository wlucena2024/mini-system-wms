package mini.system.wms.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class ReposicaoEstoqueService {
    public record Sugestao(String sku, String produto, long produtoLocalId, long outraUnidadeId, String outraUnidade,
            String direcao, long faltante, long excedente, long quantidade, boolean controlaLote) {}
    public record Pagina(List<Sugestao> sugestoes, boolean temMais) {}
    private record Vinculo(long id, String nome, boolean envia, boolean recebe) {}
    private record Estoque(long id, String sku, String nome, long minimo, long livre, long transito, boolean lote) {
        long falta() { return Math.max(0, minimo - livre - transito); }
        long sobra() { return Math.max(0, livre - minimo); }
    }

    // O saldo rastreado usa apenas lotes válidos e livres por posição.
    private static final String ESTOQUE = """
            select p.id,p.codigo,p.nome,p.estoqueminimo,
                case when p.controla_lote then coalesce(livre.valido,0) else p.saldofisico - p.saldoreservado end,
                coalesce(transito.quantidade,0),p.controla_lote
            from produto p
            left join lateral (
                select sum(s.quantidade - coalesce(r.reservado,0)) valido
                from lote_estoque l join saldo_lote s on s.lote_id = l.id
                left join lateral (select sum(x.quantidade) reservado from reserva_lote x where x.saldo_id = s.id) r on true
                where p.controla_lote and l.produto_id = p.id and l.validade >= :hoje and l.bloqueado_em is null and s.quantidade > 0
            ) livre on true
            left join lateral (
                select sum(t.quantidade - t.recebida) quantidade from transferencia_estoque t
                where t.destino_id = p.armazem_id and t.sku = p.codigo and t.encerrada_em is null
                    and (t.validade is null or t.validade >= :hoje)
            ) transito on true
            where p.armazem_id = :unidade and p.ativo
            """;

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;

    public ReposicaoEstoqueService(EntityManager em, ArmazemAutenticado autenticado) {
        this.em = em;
        this.autenticado = autenticado;
    }

    public Pagina listar(String busca, int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        long atual = autenticado.exigirUsuario().armazem.id;
        var locais = em.unwrap(org.hibernate.Session.class).createNativeQuery(ESTOQUE + """
                and (position(lower(:busca) in lower(p.codigo)) > 0 or position(lower(:busca) in lower(p.nome)) > 0)
                order by p.codigo,p.id
                """, Object[].class).setParameter("unidade", atual).setParameter("hoje", HorarioOperacional.hoje())
                .setParameter("busca", busca == null ? "" : busca.strip())
                .setFirstResult(pagina * 50).setMaxResults(51).getResultList();
        var estoqueLocal = locais.stream().limit(50).map(ReposicaoEstoqueService::estoque).toList();
        if (estoqueLocal.isEmpty()) return new Pagina(List.of(), false);

        var vinculos = em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select a.id,a.nome,
                    bool_or(v.origem_id = :unidade),bool_or(v.destino_id = :unidade)
                from vinculo_transferencia v join armazem a on a.id =
                    case when v.origem_id = :unidade then v.destino_id else v.origem_id end
                where v.ativo and (v.origem_id = :unidade or v.destino_id = :unidade) and a.status = 'ATIVO'
                group by a.id,a.nome order by a.id
                """, Object[].class).setParameter("unidade", atual).getResultList().stream()
                .map(r -> new Vinculo(numero(r[0]), (String) r[1], (boolean) r[2], (boolean) r[3])).toList();

        var skus = estoqueLocal.stream().map(Estoque::sku).toList();
        var sugestoes = new ArrayList<Sugestao>();
        // A consulta usa o mesmo RLS dos saldos normais, em cada unidade ligada.
        // O contexto anterior é restaurado antes de retornar. Falhas revertem a transação.
        for (var vinculo : vinculos) {
            definirUnidade(vinculo.id());
            Map<String, Estoque> remoto = em.unwrap(org.hibernate.Session.class).createNativeQuery(ESTOQUE + " and p.codigo in (:skus)", Object[].class)
                    .setParameter("unidade", vinculo.id()).setParameter("hoje", HorarioOperacional.hoje()).setParameter("skus", skus)
                    .getResultList().stream().map(ReposicaoEstoqueService::estoque)
                    .collect(Collectors.toMap(Estoque::sku, Function.identity()));
            for (var local : estoqueLocal) {
                var outro = remoto.get(local.sku());
                if (outro == null || outro.lote() != local.lote()) continue;
                if (vinculo.envia() && local.sobra() > 0 && outro.falta() > 0) {
                    sugestoes.add(sugestao(local, vinculo, "ENVIAR", outro.falta(), local.sobra()));
                }
                if (vinculo.recebe() && local.falta() > 0 && outro.sobra() > 0) {
                    sugestoes.add(sugestao(local, vinculo, "RECEBER", local.falta(), outro.sobra()));
                }
            }
        }
        if (!vinculos.isEmpty()) definirUnidade(atual);
        sugestoes.sort(Comparator.comparing(Sugestao::sku).thenComparing(Sugestao::quantidade, Comparator.reverseOrder()));
        return new Pagina(sugestoes, locais.size() > 50);
    }

    private void definirUnidade(long unidade) {
        em.createNativeQuery("select public.wms_definir_unidade(:unidade)").setParameter("unidade", unidade).getSingleResult();
    }

    private static Sugestao sugestao(Estoque local, Vinculo outro, String direcao, long falta, long sobra) {
        return new Sugestao(local.sku(), local.nome(), local.id(), outro.id(), outro.nome(), direcao,
                falta, sobra, Math.min(falta, sobra), local.lote());
    }

    private static Estoque estoque(Object[] r) {
        return new Estoque(numero(r[0]), (String)r[1], (String)r[2], numero(r[3]), numero(r[4]), numero(r[5]), (boolean)r[6]);
    }
    private static long numero(Object valor) { return ((Number) valor).longValue(); }
}
