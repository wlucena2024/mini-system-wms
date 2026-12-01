package mini.system.wms.integracao;

import static mini.system.wms.integracao.IntegracaoTipos.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

@ApplicationScoped
class IntegracaoFila {
    record Entrega(long id, UUID eventoId, String evento, String payload, int tentativa, String nome,
            String url, String metodo, String contentType, Autenticacao autenticacao, String usuario, String segredo) {}

    private final EntityManager em;
    private final IntegracaoLogs logs;

    IntegracaoFila(EntityManager em, IntegracaoLogs logs) {
        this.em = em;
        this.logs = logs;
    }

    @Transactional
    public List<Long> unidadesAtivas() {
        return em.createQuery("select id from Armazem where status = 'ATIVO' order by id", Long.class).getResultList();
    }

    @Transactional
    public Entrega reservar(long unidade) {
        fixarEscopo(unidade);
        em.createNativeQuery("""
                update public.integracao_entrega e set estado = 'CANCELADA'
                from public.integracao_destino d where d.id = e.destino_id
                  and e.estado in ('PENDENTE', 'ENVIANDO') and e.proxima_em <= now()
                  and (not d.ativo or e.destino_versao <> d.versao)
                """).executeUpdate();
        var linha = (Object[]) em.createNativeQuery("""
                select e.id, e.evento_id, e.evento, e.payload, e.tentativas, d.nome, d.url, d.metodo, d.content_type,
                    d.autenticacao, d.usuario, d.segredo
                from public.integracao_entrega e join public.integracao_destino d on d.id = e.destino_id
                where d.ativo and d.versao = e.destino_versao and e.estado in ('PENDENTE', 'ENVIANDO')
                    and e.proxima_em <= now()
                order by e.proxima_em, e.id limit 1 for update of e skip locked
                """).getSingleResultOrNull();
        if (linha == null) return null;
        long id = IntegracaoSql.longo(linha[0]);
        int tentativa = IntegracaoSql.inteiro(linha[4]) + 1;
        em.createNativeQuery("""
                update public.integracao_entrega set tentativas = ?2, estado = 'ENVIANDO',
                    proxima_em = now() + interval '90 seconds' where id = ?1
                """).setParameter(1, id).setParameter(2, tentativa).executeUpdate();
        return new Entrega(id, (UUID) linha[1], (String) linha[2], (String) linha[3], tentativa, (String) linha[5],
                (String) linha[6], (String) linha[7], (String) linha[8], Autenticacao.valueOf((String) linha[9]),
                (String) linha[10], (String) linha[11]);
    }

    @Transactional
    public void concluir(long unidade, Entrega entrega, IntegracaoHttp.Resultado resultado, long duracaoMs) {
        fixarEscopo(unidade);
        int status = resultado.status();
        boolean sucesso = status >= 200 && status < 300;
        boolean repetir = (status == 0 || status == 408 || status == 429 || status >= 500) && entrega.tentativa() < 4;
        int espera = switch (entrega.tentativa()) {
            case 1 -> 30;
            case 2 -> 120;
            default -> 600;
        };
        int atualizada = em.createNativeQuery("""
                update public.integracao_entrega e
                set estado = case when ?3 = 'PENDENTE' and (not d.ativo or d.versao <> e.destino_versao)
                    then 'CANCELADA' else ?3 end, proxima_em = now() + ?4 * interval '1 second'
                from public.integracao_destino d
                where e.id = ?1 and e.tentativas = ?2 and e.estado = 'ENVIANDO' and d.id = e.destino_id
                """).setParameter(1, entrega.id()).setParameter(2, entrega.tentativa())
                .setParameter(3, sucesso ? "ENTREGUE" : repetir ? "PENDENTE" : "FALHA")
                .setParameter(4, repetir ? espera : 0).executeUpdate();
        if (atualizada == 0) return;
        URI url = URI.create(entrega.url());
        String endpoint = "https://" + url.getHost() + (url.getRawPath() == null ? "" : url.getRawPath());
        logs.registrar(Direcao.SAIDA, entrega.nome(), entrega.evento(), entrega.metodo(), endpoint, status,
                entrega.tentativa(), entrega.id(), duracaoMs, entrega.payload(), resultado.resposta());
    }

    private void fixarEscopo(long unidade) {
        em.createNativeQuery("select public.wms_definir_unidade(?1)").setParameter(1, unidade).getSingleResult();
    }
}
