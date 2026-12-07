BEGIN;

CREATE TABLE IF NOT EXISTS public.estrategia_rastreio (
    armazem_id bigint PRIMARY KEY REFERENCES public.armazem(id) ON DELETE CASCADE,
    automatico boolean NOT NULL,
    prefixo varchar(16) NOT NULL CHECK (prefixo ~ '^[A-Z][A-Z0-9-]{0,15}$'),
    proximo bigint NOT NULL CHECK (proximo BETWEEN 1 AND 1000000000000),
    digitos smallint NOT NULL CHECK (digitos BETWEEN 1 AND 12)
);
ALTER TABLE public.estrategia_rastreio ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.estrategia_rastreio FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.estrategia_rastreio;
CREATE POLICY isolamento_unidade ON public.estrategia_rastreio
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));

ALTER TABLE public.carga_transporte ADD COLUMN IF NOT EXISTS rastreio_interno varchar(120);
CREATE UNIQUE INDEX IF NOT EXISTS uq_carga_rastreio_interno ON public.carga_transporte (armazem_id, rastreio_interno)
    WHERE rastreio_interno IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_carga_rastreio_codigo ON public.carga_transporte (armazem_id, upper(rastreio))
    WHERE rastreio IS NOT NULL;

COMMIT;
