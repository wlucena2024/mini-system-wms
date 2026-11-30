BEGIN;

ALTER TABLE public.produto ADD COLUMN IF NOT EXISTS custo_medio_unitario numeric(22,8);
ALTER TABLE public.movimentacao_estoque ADD COLUMN IF NOT EXISTS custo_unitario numeric(22,8);
ALTER TABLE public.recebimento_item
    ALTER COLUMN valor_unitario TYPE numeric(18,6),
    ALTER COLUMN valor_unitario DROP NOT NULL;

-- O preço existente e os valores já gravados nos documentos são preservados.
-- Para os saldos anteriores, as notas confirmadas dão uma estimativa inicial.
DO $migracao$
DECLARE
    unidade bigint;
BEGIN
    FOR unidade IN SELECT id FROM public.armazem LOOP
        PERFORM set_config('pontewms.armazem_id', unidade::text, true);
        UPDATE public.produto p
        SET custo_medio_unitario = custos.media
        FROM (
            SELECT i.produto_id,
                sum(i.valor_unitario * coalesce(i.quantidade_recebida, i.quantidade))
                    / nullif(sum(coalesce(i.quantidade_recebida, i.quantidade)), 0) AS media
            FROM public.recebimento_item i
            JOIN public.recebimento r
                ON r.armazem_id = i.armazem_id AND r.id = i.recebimento_id
            WHERE i.armazem_id = unidade AND r.status = 'CONFIRMADO'
                AND i.valor_unitario IS NOT NULL
            GROUP BY i.produto_id
        ) custos
        WHERE p.armazem_id = unidade AND p.id = custos.produto_id
            AND p.saldofisico > 0 AND p.custo_medio_unitario IS NULL;
    END LOOP;
END;
$migracao$;

COMMIT;
