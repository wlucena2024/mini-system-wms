BEGIN;

ALTER TABLE public.meta_dashboard
    ADD COLUMN IF NOT EXISTS fechada_em timestamp,
    ADD COLUMN IF NOT EXISTS fechada_por varchar(120),
    ADD COLUMN IF NOT EXISTS realizado_fechado numeric,
    ADD COLUMN IF NOT EXISTS dias_fechados jsonb,
    ADD COLUMN IF NOT EXISTS justificativa varchar(1000);

COMMIT;
