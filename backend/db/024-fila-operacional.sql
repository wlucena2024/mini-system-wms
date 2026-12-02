BEGIN;
CREATE TABLE IF NOT EXISTS public.tarefa_pedido (
    armazem_id bigint NOT NULL DEFAULT nullif(current_setting('pontewms.armazem_id', true), '')::bigint,
    pedido_id bigint NOT NULL,
    etapa varchar(16) NOT NULL CHECK (etapa IN ('SEPARACAO','CONFERENCIA','EXPEDICAO')),
    usuario_id bigint REFERENCES public.usuario(id) ON DELETE SET NULL,
    prioridade integer NOT NULL CHECK (prioridade BETWEEN 0 AND 2),
    atribuido_em timestamp NOT NULL,
    PRIMARY KEY (armazem_id, pedido_id, etapa),
    FOREIGN KEY (armazem_id, pedido_id) REFERENCES public.pedido(armazem_id, id)
);
ALTER TABLE public.tarefa_pedido ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tarefa_pedido FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.tarefa_pedido;
CREATE POLICY isolamento_unidade ON public.tarefa_pedido
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));
COMMIT;