-- ============================================================
--  Estratégia de Pedido: janela de dias da semana do Dashboard
-- ============================================================
--  Rode ANTES de subir o backend com a nova versão da entidade.
--  Banco: wms_db (o mesmo da URL do application.properties).
--
--  PowerShell:
--    psql -U wms_user -d wms_db -f backend/db/002-dias-semana-dashboard.sql
--
--  É idempotente: pode rodar mais de uma vez sem erro.
-- ============================================================

-- 1) Coluna nova. DEFAULT 7 preenche a linha singleton já existente
--    (7 = segunda a domingo) e evita o erro "contém valores nulos"
--    que o Hibernate (generation=update) daria ao tentar criar NOT NULL.
ALTER TABLE estrategia_pedido
    ADD COLUMN IF NOT EXISTS dias_semana_dashboard integer NOT NULL DEFAULT 7;

-- 2) Regra de domínio no banco: só aceita de 1 a 7 dias.
DO
$$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_estrategia_pedido_dias_semana'
    ) THEN
        ALTER TABLE estrategia_pedido
            ADD CONSTRAINT ck_estrategia_pedido_dias_semana
            CHECK (dias_semana_dashboard BETWEEN 1 AND 7);
    END IF;
END
$$;

-- 3) Conferência
SELECT id, dias_semana_dashboard FROM estrategia_pedido;
