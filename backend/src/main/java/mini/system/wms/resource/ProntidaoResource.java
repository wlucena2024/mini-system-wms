package mini.system.wms.resource;

import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/q/health")
@Produces(MediaType.APPLICATION_JSON)
public class ProntidaoResource {
    private final DataSource datasource;

    public ProntidaoResource(DataSource datasource) {
        this.datasource = datasource;
    }

    @GET
    public Response vive() {
        return resposta(true);
    }

    @GET
    @Path("/ready")
    public Response pronta() {
        try (var conexao = datasource.getConnection(); var consulta = conexao.createStatement()) {
            consulta.setQueryTimeout(3);
            try (var resultado = consulta.executeQuery("""
                    select count(*) = 11 from pg_class c join pg_namespace n on n.oid = c.relnamespace
                    where n.nspname = 'public' and c.relrowsecurity and c.relforcerowsecurity
                      and c.relname in ('produto', 'inventario', 'operacao_idempotente', 'divergencia_separacao',
                          'volume_checkout', 'volume_checkout_item', 'historico_estrategia',
                          'integracao_chave', 'integracao_destino', 'integracao_entrega', 'integracao_log')
                      and exists (select 1 from information_schema.columns where table_schema = 'public'
                          and table_name = 'produto' and column_name = 'custo_medio_unitario')
                      and exists (select 1 from information_schema.columns where table_schema = 'public'
                          and table_name = 'volume_checkout' and column_name = 'caixa_fechada')
                      and exists (select 1 from information_schema.columns where table_schema = 'public'
                          and table_name = 'integracao_destino' and column_name = 'excluido_em')
                    """)) {
                return resposta(resultado.next() && resultado.getBoolean(1));
            }
        } catch (SQLException erro) {
            return resposta(false);
        }
    }

    private Response resposta(boolean disponivel) {
        return Response.status(disponivel ? 200 : 503)
                .header("Cache-Control", "no-store")
                .entity(Map.of("status", disponivel ? "UP" : "DOWN"))
                .build();
    }
}
