BEGIN;
-- NULL identifica contas anteriores à migração. Novas contas recebem uma máscara explícita.
ALTER TABLE public.usuario ADD COLUMN IF NOT EXISTS permissoes_telas bigint;
COMMIT;
