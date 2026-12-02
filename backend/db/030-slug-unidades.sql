BEGIN;

ALTER TABLE public.armazem ADD COLUMN IF NOT EXISTS slug varchar(63);

WITH nomes AS (
    SELECT id, trim(both '-' from regexp_replace(
        translate(lower(coalesce(nullif(trim(nome_fantasia), ''), nome)),
            'áàâãäéèêëíìîïóòôõöúùûüçñ', 'aaaaaeeeeiiiiooooouuuucn'),
        '[^a-z0-9]+', '-', 'g')) AS base
    FROM public.armazem WHERE slug IS NULL
)
UPDATE public.armazem a
SET slug = coalesce(nullif(rtrim(left(n.base, 63 - length(a.id::text) - 1), '-'), ''), 'unidade') || '-' || a.id
FROM nomes n WHERE a.id = n.id;

ALTER TABLE public.armazem ALTER COLUMN slug SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_armazem_slug ON public.armazem (slug);

DO $slug$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid = 'public.armazem'::regclass AND conname = 'ck_armazem_slug') THEN
        ALTER TABLE public.armazem ADD CONSTRAINT ck_armazem_slug
            CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$');
    END IF;
END;
$slug$;

COMMIT;
