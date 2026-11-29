BEGIN;
ALTER TABLE public.produto_embalagem
    ALTER COLUMN ean13 TYPE varchar(32),
    ADD COLUMN IF NOT EXISTS codigo_interno boolean NOT NULL DEFAULT false;
COMMIT;
