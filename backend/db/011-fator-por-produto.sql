BEGIN;
ALTER TABLE public.produto_embalagem
    ADD COLUMN IF NOT EXISTS fator_conversao integer,
    ADD COLUMN IF NOT EXISTS unidade_componente_id bigint,
    ADD COLUMN IF NOT EXISTS lastro integer,
    ADD COLUMN IF NOT EXISTS camadas integer,
    ADD COLUMN IF NOT EXISTS altura_cm numeric(8, 2);

DO $migracao$
DECLARE
    unidade bigint;
BEGIN
    FOR unidade IN SELECT id FROM public.armazem LOOP
        PERFORM public.wms_definir_unidade(unidade);
        UPDATE public.produto_embalagem e
           SET fator_conversao = medida.fator_conversao / base.fator_conversao
          FROM public.produto p
          JOIN public.unidade_medida base ON base.id = p.unidade_medida_id,
               public.unidade_medida medida
         WHERE e.produto_id = p.id AND e.unidade_medida_id = medida.id
           AND e.fator_conversao IS NULL
           AND medida.fator_conversao % base.fator_conversao = 0;
        IF EXISTS (SELECT 1 FROM public.produto_embalagem WHERE fator_conversao IS NULL) THEN
            RAISE EXCEPTION 'Há embalagem com fator legado incompatível na unidade %.', unidade;
        END IF;
    END LOOP;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_produto_embalagem_fator'
            AND conrelid = 'public.produto_embalagem'::regclass) THEN
        ALTER TABLE public.produto_embalagem ADD CONSTRAINT ck_produto_embalagem_fator
            CHECK (fator_conversao > 0);
        ALTER TABLE public.produto_embalagem ADD CONSTRAINT fk_embalagem_unidade_componente
            FOREIGN KEY (armazem_id, unidade_componente_id)
            REFERENCES public.unidade_medida (armazem_id, id);
    END IF;
END;
$migracao$;

ALTER TABLE public.produto_embalagem ALTER COLUMN fator_conversao SET NOT NULL;
COMMIT;
