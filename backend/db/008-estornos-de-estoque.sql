BEGIN;
ALTER TABLE public.movimentacao_estoque
    DROP CONSTRAINT IF EXISTS movimentacao_estoque_tipo_check;
ALTER TABLE public.movimentacao_estoque
    ADD CONSTRAINT movimentacao_estoque_tipo_check
    CHECK (tipo IN ('ENTRADA', 'SAIDA', 'RESERVA', 'LIBERACAO_RESERVA',
                   'ESTORNO_RECEBIMENTO', 'ESTORNO_EXPEDICAO'));
COMMIT;
