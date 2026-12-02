BEGIN;

ALTER TABLE public.inventario ADD COLUMN IF NOT EXISTS saldo_lote_id bigint,
    ADD COLUMN IF NOT EXISTS codigo_lote varchar(60), ADD COLUMN IF NOT EXISTS ultima_movimentacao_lote_id bigint;
ALTER TABLE public.retorno_estoque ADD COLUMN IF NOT EXISTS saldo_lote_id bigint;
ALTER TABLE public.transferencia_estoque ADD COLUMN IF NOT EXISTS codigo_lote varchar(60),
    ADD COLUMN IF NOT EXISTS validade date;

DO $lote$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid = 'public.inventario'::regclass AND conname = 'fk_inventario_saldo_lote') THEN
        ALTER TABLE public.inventario ADD CONSTRAINT fk_inventario_saldo_lote
            FOREIGN KEY (armazem_id, saldo_lote_id) REFERENCES public.saldo_lote(armazem_id, id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid = 'public.retorno_estoque'::regclass AND conname = 'fk_retorno_saldo_lote') THEN
        ALTER TABLE public.retorno_estoque ADD CONSTRAINT fk_retorno_saldo_lote
            FOREIGN KEY (armazem_id, saldo_lote_id) REFERENCES public.saldo_lote(armazem_id, id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid = 'public.transferencia_estoque'::regclass AND conname = 'ck_transferencia_lote') THEN
        ALTER TABLE public.transferencia_estoque ADD CONSTRAINT ck_transferencia_lote
            CHECK ((codigo_lote IS NULL) = (validade IS NULL));
    END IF;
END;
$lote$;
CREATE INDEX IF NOT EXISTS idx_retorno_saldo_lote ON public.retorno_estoque (armazem_id, saldo_lote_id)
    WHERE saldo_lote_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_inventario_saldo_lote ON public.inventario (armazem_id, saldo_lote_id)
    WHERE saldo_lote_id IS NOT NULL;

COMMIT;
