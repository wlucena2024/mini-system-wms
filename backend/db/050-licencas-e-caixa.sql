BEGIN;

ALTER TABLE public.armazem ADD COLUMN IF NOT EXISTS limite_licencas integer CHECK (limite_licencas >= 1);
UPDATE public.armazem a SET limite_licencas = greatest(1, (
    SELECT count(*) FROM public.usuario u WHERE u.armazem_id = a.id AND u.ativo
)) WHERE limite_licencas IS NULL;
ALTER TABLE public.armazem ALTER COLUMN limite_licencas SET DEFAULT 1;
ALTER TABLE public.armazem ALTER COLUMN limite_licencas SET NOT NULL;

CREATE TABLE IF NOT EXISTS public.configuracao_licencas (
    id integer PRIMARY KEY CHECK (id = 1),
    preco numeric(12,2) CHECK (preco > 0)
);
INSERT INTO public.configuracao_licencas (id) VALUES (1) ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS public.compra_licencas (
    id uuid PRIMARY KEY,
    armazem_id bigint REFERENCES public.armazem(id) ON DELETE SET NULL,
    unidade varchar(63) NOT NULL,
    solicitante varchar(120) NOT NULL,
    quantidade integer NOT NULL CHECK (quantidade BETWEEN 1 AND 1000),
    preco_unitario numeric(12,2) NOT NULL CHECK (preco_unitario > 0),
    criado_em timestamptz NOT NULL,
    estado varchar(24) NOT NULL,
    pagamento_id varchar(80) UNIQUE,
    link_pagamento varchar(500),
    vagas_aplicadas boolean NOT NULL DEFAULT false
);
CREATE INDEX IF NOT EXISTS idx_compra_licencas_unidade ON public.compra_licencas (armazem_id, criado_em DESC);
CREATE UNIQUE INDEX IF NOT EXISTS uq_compra_licencas_gerando ON public.compra_licencas (armazem_id) WHERE estado = 'GERANDO';
CREATE INDEX IF NOT EXISTS idx_compra_licencas_recentes ON public.compra_licencas (criado_em DESC);

CREATE TABLE IF NOT EXISTS public.saque_licencas (
    id uuid PRIMARY KEY,
    administrador varchar(120) NOT NULL,
    destino varchar(20) NOT NULL,
    valor numeric(12,2) NOT NULL CHECK (valor > 0),
    criado_em timestamptz NOT NULL,
    estado varchar(24) NOT NULL,
    transferencia_id varchar(80) UNIQUE
);
CREATE INDEX IF NOT EXISTS idx_saque_licencas_recentes ON public.saque_licencas (criado_em DESC);
CREATE UNIQUE INDEX IF NOT EXISTS uq_saque_licencas_enviando ON public.saque_licencas (estado) WHERE estado = 'ENVIANDO';
COMMIT;
