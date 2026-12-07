BEGIN;

ALTER TABLE public.carga_transporte
    ADD COLUMN IF NOT EXISTS coleta_prevista date,
    ADD COLUMN IF NOT EXISTS entrega_prevista date;

CREATE INDEX IF NOT EXISTS idx_carga_pendencia
    ON public.carga_transporte (armazem_id, estado, criado_em)
    WHERE estado IN ('PREPARADA', 'COLETADA');
CREATE INDEX IF NOT EXISTS idx_carga_evento_pendencia
    ON public.carga_evento (armazem_id, carga_id, evento, id DESC)
    WHERE evento IN ('COLETA', 'OCORRENCIA');

ALTER TABLE public.alerta_operacional DROP CONSTRAINT IF EXISTS alerta_operacional_tipo_check;
ALTER TABLE public.alerta_operacional ADD CONSTRAINT alerta_operacional_tipo_check
    CHECK (tipo IN ('ESTOQUE_BAIXO','PEDIDO_ATRASADO','DIVERGENCIA_SEPARACAO','DIVERGENCIA_INVENTARIO',
        'RECEBIMENTO_ATRASADO','DIVERGENCIA_RECEBIMENTO','VALIDADE_LOTE','BLOQUEIO_LOTE',
        'COLETA_ATRASADA','ENTREGA_ATRASADA'));

COMMIT;
