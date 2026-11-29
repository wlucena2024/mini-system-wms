BEGIN;
ALTER TABLE public.usuario
    ADD COLUMN IF NOT EXISTS versao_credencial bigint NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS troca_senha_obrigatoria boolean NOT NULL DEFAULT false;
COMMIT;
