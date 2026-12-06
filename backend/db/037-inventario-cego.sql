BEGIN;

ALTER TABLE public.inventario
    ADD COLUMN IF NOT EXISTS contagem_cega boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS contado_por_id bigint,
    ADD COLUMN IF NOT EXISTS quantidade_recontada integer,
    ADD COLUMN IF NOT EXISTS recontado_por varchar(120),
    ADD COLUMN IF NOT EXISTS recontado_em timestamp;

COMMIT;
