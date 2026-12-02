BEGIN;

ALTER TABLE public.estrategia_pedido ADD COLUMN IF NOT EXISTS prazo_expedicao_dashboard integer NOT NULL DEFAULT 2
    CHECK (prazo_expedicao_dashboard BETWEEN 1 AND 365);
ALTER TABLE public.usuario ADD COLUMN IF NOT EXISTS funcao_separador boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS funcao_conferente boolean NOT NULL DEFAULT false;
ALTER TABLE public.pedido ADD COLUMN IF NOT EXISTS criado_em timestamp,
    ADD COLUMN IF NOT EXISTS separado_por_id bigint,
    ADD COLUMN IF NOT EXISTS checkout_por_id bigint;
ALTER TABLE public.leitura_saida ADD COLUMN IF NOT EXISTS lido_em timestamp;
ALTER TABLE public.leitura_recebimento ADD COLUMN IF NOT EXISTS lido_em timestamp;
ALTER TABLE public.recebimento ADD COLUMN IF NOT EXISTS confirmado_em timestamp,
    ADD COLUMN IF NOT EXISTS confirmado_por_id bigint;
ALTER TABLE public.expedicao ADD COLUMN IF NOT EXISTS expedido_em timestamp,
    ADD COLUMN IF NOT EXISTS expedido_por_id bigint;

CREATE INDEX IF NOT EXISTS idx_pedido_dashboard_separado ON public.pedido (armazem_id, separado_em)
    WHERE separado_em IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_pedido_dashboard_checkout ON public.pedido (armazem_id, checkout_em)
    WHERE checkout_em IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_recebimento_dashboard ON public.recebimento (armazem_id, confirmado_em)
    WHERE confirmado_em IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_expedicao_dashboard ON public.expedicao (armazem_id, expedido_em)
    WHERE expedido_em IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_pedido_item_dashboard ON public.pedido_item (armazem_id, pedido_id);
CREATE INDEX IF NOT EXISTS idx_recebimento_item_dashboard ON public.recebimento_item (armazem_id, recebimento_id);
CREATE INDEX IF NOT EXISTS idx_leitura_recebimento_dashboard ON public.leitura_recebimento (armazem_id, recebimento_id);
CREATE INDEX IF NOT EXISTS idx_inventario_dashboard ON public.inventario (armazem_id, produto_id, contadoem DESC, id DESC)
    WHERE aprovadoem IS NOT NULL AND canceladoem IS NULL;

COMMIT;