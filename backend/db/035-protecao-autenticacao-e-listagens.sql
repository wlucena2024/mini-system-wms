BEGIN;

CREATE TABLE IF NOT EXISTS public.limite_autenticacao (
    chave varchar(64) PRIMARY KEY,
    tentativas integer NOT NULL CHECK (tentativas > 0),
    expira_em timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_limite_autenticacao_expira ON public.limite_autenticacao (expira_em);

CREATE INDEX IF NOT EXISTS idx_produto_listagem_ativo ON public.produto (armazem_id, ativo, id DESC);
CREATE INDEX IF NOT EXISTS idx_pedido_listagem_status ON public.pedido (armazem_id, status, id DESC);

CREATE OR REPLACE FUNCTION public.pontewms_busca(valor text)
RETURNS text LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE SET search_path = pg_catalog
AS $$
    SELECT regexp_replace(normalize(lower(valor), NFD), U&'[\0300-\036F]', '', 'g')
$$;

COMMIT;
