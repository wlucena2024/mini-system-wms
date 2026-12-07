package mini.system.wms.service;

import java.sql.SQLException;
import java.time.Duration;
import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class VerificacaoBanco {
    private static final String ESQUEMA = """
            select not exists (
                select 1 from (values ('produto'), ('inventario'), ('operacao_idempotente'), ('divergencia_separacao'),
                    ('tarefa_armazenagem'), ('regra_reposicao_interna'), ('onda_separacao'), ('onda_separacao_pedido'),
                    ('volume_checkout'), ('volume_checkout_item'), ('historico_estrategia'),
                    ('integracao_chave'), ('integracao_destino'), ('integracao_entrega'), ('integracao_log'),
                    ('alerta_operacional'), ('alerta_operacional_leitura'), ('alerta_operacional_atualizacao'),
                    ('endereco_estoque'), ('saldo_endereco'), ('reserva_endereco'), ('movimento_endereco'),
                    ('tarefa_pedido'), ('retorno_estoque'), ('transferencia_estoque'), ('recebimento_transferencia'),
                    ('carga_transporte'), ('carga_expedicao'), ('carga_evento'), ('carga_volume_leitura'),
                    ('estrategia_rastreio'), ('doca_operacional'), ('agenda_doca'), ('comprovante_entrega'),
                    ('portal_cliente_acesso'), ('solicitacao_devolucao'), ('solicitacao_devolucao_item'),
                    ('entidade_mestre'), ('previsao_recebimento'), ('previsao_recebimento_item'), ('ciclo_inventario'), ('lote_estoque'), ('saldo_lote'), ('reserva_lote'), ('movimento_lote'), ('decisao_lote'), ('realocacao_reserva_lote')) as esperada(nome)
                where not exists (
                    select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
                    where n.nspname = 'public' and c.relname = esperada.nome and c.relrowsecurity
                        and c.relforcerowsecurity and has_table_privilege(current_user, c.oid, 'SELECT')
                )
            ) and not exists (
                select 1 from (values ('produto','custo_medio_unitario'), ('volume_checkout','caixa_fechada'),
                    ('carga_transporte','conferencia_obrigatoria'), ('carga_transporte','carregamento_concluido_em'),
                    ('carga_transporte','rastreio_interno'), ('retorno_estoque','solicitacao_id'),
                    ('carga_transporte','carregamento_concluido_por'), ('integracao_chave','transportadora_id'),
                    ('onda_separacao_pedido','caixa_codigo'), ('carga_evento','ocorrido_em'), ('carga_evento','evento_externo_id'),
                    ('integracao_destino','excluido_em'), ('usuario','funcao_separador'), ('usuario','funcao_conferente'),
                    ('estrategia_pedido','prazo_expedicao_dashboard'), ('pedido','criado_em'),
                    ('pedido','separado_por_id'), ('pedido','checkout_por_id'), ('expedicao','expedido_em'),
                    ('expedicao','expedido_por_id'), ('recebimento','confirmado_em'), ('recebimento','confirmado_por_id'),
                    ('leitura_saida','lido_em'), ('leitura_saida','endereco_id'), ('leitura_recebimento','lido_em'),
                    ('inventario','endereco_id'), ('inventario','ciclo_id'), ('inventario','ultima_movimentacao_endereco_id'),
                    ('inventario','contagem_cega'), ('inventario','contado_por_id'), ('inventario','quantidade_recontada'),
                    ('inventario','recontado_por'), ('inventario','recontado_em'),
                    ('armazem','slug'), ('armazem','limite_licencas'), ('compra_licencas','pagamento_id'),
                    ('configuracao_licencas','preco'), ('saque_licencas','transferencia_id'),
                    ('pedido','cliente_id'), ('recebimento','fornecedor_id'), ('recebimento','previsao_id'),
                    ('expedicao','transportadora_id'), ('carga_transporte','transportadora_id'), ('vinculo_transferencia','ativo'), ('produto','controla_lote'), ('recebimento_item','codigo_lote'),
                    ('recebimento_item','validade'), ('leitura_recebimento','codigo_lote'), ('leitura_saida','saldo_lote_id'),
                    ('inventario','saldo_lote_id'), ('inventario','codigo_lote'), ('inventario','ultima_movimentacao_lote_id'),
                    ('retorno_estoque','saldo_lote_id'), ('transferencia_estoque','codigo_lote'), ('transferencia_estoque','validade'),
                    ('lote_estoque','bloqueado_em'), ('lote_estoque','motivo_bloqueio'))
                    as esperada(tabela,coluna)
                where not exists (select 1 from information_schema.columns c where c.table_schema = 'public'
                    and c.table_name = esperada.tabela and c.column_name = esperada.coluna)
            ) and (select count(*) = 4 from (values ('SELECT'), ('INSERT'), ('UPDATE'), ('DELETE')) p(privilegio)
                    where has_table_privilege(current_user, to_regclass('public.limite_autenticacao'), p.privilegio))
              and coalesce(has_function_privilege(current_user, to_regprocedure('public.pontewms_busca(text)'), 'EXECUTE'), false)
              and coalesce(has_table_privilege(current_user, to_regclass('public.previsao_recebimento_totais'), 'SELECT'), false)
              and coalesce(has_table_privilege(current_user, to_regclass('public.previsao_recebimento_saldo'), 'SELECT'), false)
            """;

    private record Resultado(boolean pronto, long verificadoEm) {}
    private final DataSource datasource;
    private volatile Resultado ultimo;

    public VerificacaoBanco(DataSource datasource) {
        this.datasource = datasource;
    }

    public boolean prontaParaRequisicao() {
        var atual = ultimo;
        if (atual != null && System.nanoTime() - atual.verificadoEm() < validade(atual)) return atual.pronto();
        synchronized (this) {
            atual = ultimo;
            if (atual != null && System.nanoTime() - atual.verificadoEm() < validade(atual)) return atual.pronto();
            return verificar();
        }
    }

    public boolean verificar() {
        boolean pronta = false;
        try (var conexao = datasource.getConnection(); var consulta = conexao.createStatement()) {
            consulta.setQueryTimeout(3);
            try (var resultado = consulta.executeQuery(ESQUEMA)) {
                pronta = resultado.next() && resultado.getBoolean(1);
            }
        } catch (SQLException erro) {
            pronta = false;
        }
        ultimo = new Resultado(pronta, System.nanoTime());
        return pronta;
    }

    private static long validade(Resultado resultado) {
        return Duration.ofSeconds(resultado.pronto() ? 20 : 2).toNanos();
    }
}
