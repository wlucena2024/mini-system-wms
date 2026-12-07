BEGIN;
CREATE TABLE IF NOT EXISTS public.comprovante_entrega (
    armazem_id bigint NOT NULL,
    pedido_id bigint NOT NULL,
    carga_id bigint NOT NULL,
    recebido_por varchar(120) NOT NULL,
    recebido_em timestamp NOT NULL,
    registrado_por varchar(120) NOT NULL,
    registrado_em timestamp NOT NULL,
    tipo_arquivo varchar(20) NOT NULL CHECK (tipo_arquivo IN ('application/pdf','image/jpeg','image/png')),
    arquivo bytea NOT NULL CHECK (octet_length(arquivo) BETWEEN 1 AND 4194304),
    PRIMARY KEY (armazem_id, pedido_id),
    FOREIGN KEY (armazem_id,pedido_id) REFERENCES public.pedido(armazem_id,id),
    FOREIGN KEY (armazem_id,carga_id) REFERENCES public.carga_transporte(armazem_id,id)
);
CREATE INDEX IF NOT EXISTS idx_comprovantes_carga ON public.comprovante_entrega (armazem_id, carga_id);
ALTER TABLE public.comprovante_entrega ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.comprovante_entrega FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.comprovante_entrega;
CREATE POLICY isolamento_unidade ON public.comprovante_entrega
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));
COMMIT;
