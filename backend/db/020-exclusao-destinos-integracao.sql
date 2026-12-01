BEGIN;

ALTER TABLE public.integracao_destino
    ADD COLUMN IF NOT EXISTS excluido_em timestamptz CHECK (excluido_em IS NULL OR NOT ativo);

CREATE UNIQUE INDEX IF NOT EXISTS uq_integracao_destino_nome_em_uso
    ON public.integracao_destino (armazem_id, nome) WHERE excluido_em IS NULL;

ALTER TABLE public.integracao_destino DROP CONSTRAINT IF EXISTS integracao_destino_armazem_id_nome_key;

COMMIT;
