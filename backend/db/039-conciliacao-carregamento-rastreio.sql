BEGIN;

ALTER TABLE public.carga_transporte
    ADD COLUMN IF NOT EXISTS conferencia_obrigatoria boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS carregamento_concluido_em timestamp,
    ADD COLUMN IF NOT EXISTS carregamento_concluido_por varchar(120);
ALTER TABLE public.carga_transporte ALTER COLUMN conferencia_obrigatoria SET DEFAULT true;

CREATE TABLE IF NOT EXISTS public.carga_volume_leitura (
    armazem_id bigint NOT NULL DEFAULT nullif(current_setting('pontewms.armazem_id', true), '')::bigint,
    carga_id bigint NOT NULL,
    volume_id bigint NOT NULL,
    lido_em timestamp NOT NULL DEFAULT localtimestamp,
    lido_por varchar(120) NOT NULL,
    PRIMARY KEY (armazem_id,carga_id,volume_id),
    FOREIGN KEY (armazem_id,carga_id) REFERENCES public.carga_transporte(armazem_id,id),
    FOREIGN KEY (armazem_id,volume_id) REFERENCES public.volume_checkout(armazem_id,id)
);
ALTER TABLE public.carga_volume_leitura ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.carga_volume_leitura FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.carga_volume_leitura;
CREATE POLICY isolamento_unidade ON public.carga_volume_leitura
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));

ALTER TABLE public.onda_separacao_pedido ADD COLUMN IF NOT EXISTS caixa_codigo varchar(20);
ALTER TABLE public.integracao_chave ADD COLUMN IF NOT EXISTS transportadora_id bigint;
DO $fk$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'public.integracao_chave'::regclass
            AND conname = 'fk_integracao_chave_transportadora') THEN
        ALTER TABLE public.integracao_chave ADD CONSTRAINT fk_integracao_chave_transportadora
            FOREIGN KEY (armazem_id,transportadora_id) REFERENCES public.entidade_mestre(armazem_id,id);
    END IF;
END;
$fk$;

ALTER TABLE public.carga_evento
    ADD COLUMN IF NOT EXISTS ocorrido_em timestamptz,
    ADD COLUMN IF NOT EXISTS evento_externo_id varchar(120);
CREATE UNIQUE INDEX IF NOT EXISTS uq_carga_evento_externo
    ON public.carga_evento (armazem_id,carga_id,evento_externo_id) WHERE evento_externo_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_carga_rastreio_transportadora
    ON public.carga_transporte (armazem_id,transportadora_id,rastreio) WHERE rastreio IS NOT NULL;

COMMIT;
