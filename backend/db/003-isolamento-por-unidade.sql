\set ON_ERROR_STOP on
\if :{?unidade_legado}
\else
  \set unidade_legado ''
\endif

BEGIN;
SELECT set_config('pontewms.unidade_legado', :'unidade_legado', true);

DO $migracao$
DECLARE
    unidades_operacionais constant text[] := ARRAY[
        'alerta_estoque', 'estrategia_estoque', 'estrategia_expedicao', 'estrategia_pedido',
        'estrategia_recebimento', 'expedicao', 'movimentacao_estoque', 'pedido', 'pedido_item',
        'produto', 'recebimento', 'recebimento_item', 'unidade_medida'
    ];
    legado bigint := nullif(current_setting('pontewms.unidade_legado', true), '')::bigint;
    tabela text;
    tem_registros boolean;
    regra record;
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = current_user AND (rolsuper OR rolbypassrls)) THEN
        RAISE EXCEPTION 'Execute esta migração com o usuário comum da aplicação, sem BYPASSRLS';
    END IF;
    IF to_regprocedure('public.wms_definir_unidade(bigint)') IS NOT NULL THEN
        RETURN;
    END IF;
    IF legado IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.armazem WHERE id = legado) THEN
        RAISE EXCEPTION 'A unidade legada % não existe', legado;
    END IF;

    -- Bloqueia as tabelas em conjunto antes de associar os registros existentes.
    FOREACH tabela IN ARRAY unidades_operacionais LOOP
        EXECUTE format('LOCK TABLE public.%I IN ACCESS EXCLUSIVE MODE', tabela);
    END LOOP;

    FOREACH tabela IN ARRAY unidades_operacionais LOOP
        IF legado IS NULL THEN
            EXECUTE format('SELECT EXISTS (SELECT 1 FROM public.%I)', tabela) INTO tem_registros;
            IF tem_registros THEN
                RAISE EXCEPTION 'Há dados existentes em %. Informe -v unidade_legado=<id confirmado>', tabela;
            END IF;
        END IF;

        EXECUTE format('ALTER TABLE public.%I ADD COLUMN armazem_id bigint', tabela);
        IF legado IS NOT NULL THEN
            EXECUTE format('UPDATE public.%I SET armazem_id = $1', tabela) USING legado;
        END IF;
        EXECUTE format(
            'ALTER TABLE public.%I
               ALTER COLUMN armazem_id SET NOT NULL,
               ALTER COLUMN armazem_id SET DEFAULT nullif(current_setting(''pontewms.armazem_id'', true), '''')::bigint,
               ADD CONSTRAINT fk_%s_armazem FOREIGN KEY (armazem_id) REFERENCES public.armazem(id)',
            tabela, tabela);

        IF tabela LIKE 'estrategia_%' THEN
            -- Cada unidade tem sua própria estratégia com id 1.
            SELECT conname INTO STRICT regra FROM pg_constraint
              WHERE conrelid = format('public.%I', tabela)::regclass AND contype = 'p';
            EXECUTE format('ALTER TABLE public.%I DROP CONSTRAINT %I, ADD PRIMARY KEY (armazem_id, id)',
                tabela, regra.conname);
        ELSE
            EXECUTE format('CREATE UNIQUE INDEX %I ON public.%I (armazem_id, id)',
                'uq_' || tabela || '_armazem_id', tabela);
        END IF;
    END LOOP;

    -- SKU, sigla e número de pedido devem ser únicos dentro da unidade.
    FOR regra IN
        SELECT c.conname, v.tabela, v.coluna
        FROM (VALUES ('produto', 'codigo'), ('unidade_medida', 'sigla'), ('pedido', 'numero')) v(tabela, coluna)
        JOIN pg_attribute a ON a.attrelid = format('public.%I', v.tabela)::regclass AND a.attname = v.coluna
        JOIN pg_constraint c ON c.conrelid = a.attrelid AND c.contype = 'u' AND c.conkey = ARRAY[a.attnum]
    LOOP
        EXECUTE format('ALTER TABLE public.%I DROP CONSTRAINT %I', regra.tabela, regra.conname);
    END LOOP;
    CREATE UNIQUE INDEX uq_produto_armazem_codigo ON public.produto (armazem_id, codigo);
    CREATE UNIQUE INDEX uq_unidade_medida_armazem_sigla ON public.unidade_medida (armazem_id, sigla);
    CREATE UNIQUE INDEX uq_pedido_armazem_numero ON public.pedido (armazem_id, numero);

    -- Reforça as referências já existentes: um item ou movimento só aponta para dados da mesma unidade.
    FOR regra IN
        SELECT origem.relname AS tabela, destino.relname AS referenciada, a.attname AS coluna,
               c.confdeltype, c.confupdtype
        FROM pg_constraint c
        JOIN pg_class origem ON origem.oid = c.conrelid
        JOIN pg_class destino ON destino.oid = c.confrelid
        JOIN pg_attribute a ON a.attrelid = origem.oid AND a.attnum = c.conkey[1]
        JOIN pg_attribute b ON b.attrelid = destino.oid AND b.attnum = c.confkey[1]
        WHERE c.contype = 'f' AND cardinality(c.conkey) = 1 AND b.attname = 'id'
          AND origem.relnamespace = 'public'::regnamespace AND destino.relnamespace = 'public'::regnamespace
          AND origem.relname = ANY(unidades_operacionais) AND destino.relname = ANY(unidades_operacionais)
    LOOP
        EXECUTE format(
            'ALTER TABLE public.%I ADD CONSTRAINT %I FOREIGN KEY (armazem_id, %I) REFERENCES public.%I (armazem_id, id)',
            regra.tabela, 'fk_' || regra.tabela || '_unidade_' || regra.coluna,
            regra.coluna, regra.referenciada);
    END LOOP;

    FOREACH tabela IN ARRAY unidades_operacionais LOOP
        EXECUTE format(
            'CREATE POLICY isolamento_unidade ON public.%I
             USING (armazem_id = (SELECT nullif(current_setting(''pontewms.armazem_id'', true), '''')::bigint))
             WITH CHECK (armazem_id = (SELECT nullif(current_setting(''pontewms.armazem_id'', true), '''')::bigint))',
            tabela);
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', tabela);
        EXECUTE format('ALTER TABLE public.%I FORCE ROW LEVEL SECURITY', tabela);
    END LOOP;
END;
$migracao$;

-- Usada em toda transação operacional. Sem a migração, a API falha antes de consultar os dados.
CREATE OR REPLACE FUNCTION public.wms_definir_unidade(unidade bigint)
RETURNS bigint LANGUAGE plpgsql SECURITY INVOKER AS $funcao$
BEGIN
    IF unidade IS NULL OR NOT row_security_active('public.produto') THEN
        RAISE EXCEPTION 'Isolamento de unidade indisponível para o usuário do banco';
    END IF;
    PERFORM set_config('pontewms.armazem_id', unidade::text, true);
    RETURN unidade;
END;
$funcao$;

COMMIT;
