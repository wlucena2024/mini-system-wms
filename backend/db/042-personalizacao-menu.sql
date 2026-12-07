BEGIN;

CREATE TABLE IF NOT EXISTS public.menu_unidade (
    armazem_id bigint PRIMARY KEY REFERENCES public.armazem(id) ON DELETE CASCADE,
    configuracao jsonb NOT NULL,
    versao bigint NOT NULL CHECK (versao > 0)
);

CREATE TABLE IF NOT EXISTS public.menu_autorizacao (
    armazem_id bigint NOT NULL REFERENCES public.armazem(id) ON DELETE CASCADE,
    usuario_id bigint NOT NULL REFERENCES public.usuario(id) ON DELETE CASCADE,
    assinatura char(64) NOT NULL,
    expira_em timestamp NOT NULL,
    PRIMARY KEY (armazem_id, usuario_id)
);

DO $rls$
DECLARE tabela text;
BEGIN
    FOREACH tabela IN ARRAY ARRAY['menu_unidade','menu_autorizacao'] LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', tabela);
        EXECUTE format('ALTER TABLE public.%I FORCE ROW LEVEL SECURITY', tabela);
        EXECUTE format('DROP POLICY IF EXISTS isolamento_unidade ON public.%I', tabela);
        EXECUTE format($p$CREATE POLICY isolamento_unidade ON public.%I
            USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
            WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))$p$, tabela);
    END LOOP;
END;
$rls$;

COMMIT;
