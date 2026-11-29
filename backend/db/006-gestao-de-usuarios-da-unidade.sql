BEGIN;
ALTER TABLE public.usuario
    ADD COLUMN IF NOT EXISTS gerencia_usuarios boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS motivo_suspensao varchar(255);
COMMIT;
