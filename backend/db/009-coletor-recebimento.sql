BEGIN;
ALTER TABLE public.produto ADD COLUMN IF NOT EXISTS ean13 varchar(13);
CREATE UNIQUE INDEX IF NOT EXISTS uq_produto_unidade_ean13
    ON public.produto (armazem_id, ean13) WHERE ean13 IS NOT NULL;

ALTER TABLE public.recebimento ADD COLUMN IF NOT EXISTS nota_fiscal varchar(60);
CREATE UNIQUE INDEX IF NOT EXISTS uq_recebimento_unidade_nota
    ON public.recebimento (armazem_id, lower(btrim(fornecedor)), nota_fiscal)
    WHERE nota_fiscal IS NOT NULL;

ALTER TABLE public.recebimento_item
    ADD COLUMN IF NOT EXISTS quantidade_conferida integer NOT NULL DEFAULT 0;
ALTER TABLE public.estrategia_recebimento
    ADD COLUMN IF NOT EXISTS coletor_ativo boolean NOT NULL DEFAULT false;
COMMIT;
