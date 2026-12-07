BEGIN;

CREATE TABLE IF NOT EXISTS public.meta_dashboard (
    armazem_id bigint NOT NULL REFERENCES public.armazem(id),
    area varchar(20) NOT NULL CHECK (area IN ('PEDIDOS','RECEBIMENTO','SEPARACAO','CONFERENCIA',
        'EXPEDICAO','ESTOQUE','TRANSPORTE','FINANCEIRO')),
    mes date NOT NULL CHECK (extract(day from mes) = 1),
    objetivo numeric(14,2) NOT NULL CHECK (objetivo > 0 AND (area = 'FINANCEIRO' OR objetivo = trunc(objetivo))),
    versao bigint NOT NULL DEFAULT 1 CHECK (versao > 0),
    alterada_em timestamp NOT NULL,
    alterada_por varchar(120) NOT NULL,
    PRIMARY KEY (armazem_id, area, mes)
);

ALTER TABLE public.meta_dashboard ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.meta_dashboard FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.meta_dashboard;
CREATE POLICY isolamento_unidade ON public.meta_dashboard
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));

CREATE INDEX IF NOT EXISTS idx_pedido_meta_periodo ON public.pedido (armazem_id, data) WHERE status <> 'CANCELADO';
CREATE INDEX IF NOT EXISTS idx_carga_entrega_meta ON public.carga_evento
    (armazem_id, (coalesce(ocorrido_em AT TIME ZONE 'America/Sao_Paulo', registrado_em))) WHERE evento = 'ENTREGA';

COMMIT;
