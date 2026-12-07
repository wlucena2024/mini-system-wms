BEGIN;

ALTER TABLE public.armazem ADD COLUMN IF NOT EXISTS demonstracao boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS public.demonstracao_cenario (
    armazem_id bigint PRIMARY KEY REFERENCES public.armazem(id) ON DELETE CASCADE,
    recebimento_id bigint NOT NULL,
    pedido_id bigint NOT NULL,
    produto_id bigint NOT NULL,
    endereco_id bigint NOT NULL
);

ALTER TABLE public.demonstracao_cenario ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.demonstracao_cenario FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.demonstracao_cenario;
CREATE POLICY isolamento_unidade ON public.demonstracao_cenario
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));

COMMIT;
