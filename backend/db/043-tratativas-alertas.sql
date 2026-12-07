BEGIN;

CREATE TABLE IF NOT EXISTS public.alerta_tratativa (
    armazem_id bigint NOT NULL,
    alerta_id bigint NOT NULL,
    revisao bigint NOT NULL CHECK (revisao > 0),
    responsavel_id bigint NOT NULL,
    responsavel_nome varchar(150) NOT NULL,
    proxima_acao varchar(500) NOT NULL,
    prazo date NOT NULL,
    situacao varchar(24) NOT NULL CHECK (situacao IN ('PENDENTE', 'EM_ANDAMENTO', 'ACAO_CONCLUIDA')),
    registrada_por varchar(120) NOT NULL,
    registrada_em timestamp NOT NULL,
    PRIMARY KEY (armazem_id, alerta_id, revisao),
    FOREIGN KEY (armazem_id, alerta_id) REFERENCES public.alerta_operacional(armazem_id, id) ON DELETE CASCADE
);

ALTER TABLE public.alerta_tratativa ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.alerta_tratativa FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS isolamento_unidade ON public.alerta_tratativa;
CREATE POLICY isolamento_unidade ON public.alerta_tratativa
    USING (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint))
    WITH CHECK (armazem_id = (SELECT nullif(current_setting('pontewms.armazem_id', true), '')::bigint));

COMMIT;
