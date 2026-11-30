BEGIN;

ALTER TABLE public.volume_checkout
    ADD COLUMN IF NOT EXISTS caixa_fechada boolean NOT NULL DEFAULT false;

-- Inclui checkouts antigos já concluídos que ainda aguardam uma expedição.
DO $migracao$
DECLARE unidade bigint;
BEGIN
    FOR unidade IN SELECT id FROM public.armazem LOOP
        PERFORM set_config('pontewms.armazem_id', unidade::text, true);
        INSERT INTO public.expedicao (armazem_id, pedido_id, data, status)
        SELECT p.armazem_id, p.id, p.checkout_em::date, 'PENDENTE'
        FROM public.pedido p
        WHERE p.armazem_id = unidade AND p.checkout_em IS NOT NULL
            AND p.status IN ('RESERVADO', 'BAIXADO')
            AND NOT EXISTS (SELECT 1 FROM public.expedicao e
                WHERE e.armazem_id = p.armazem_id AND e.pedido_id = p.id)
        ON CONFLICT DO NOTHING;
    END LOOP;
END;
$migracao$;

COMMIT;
