-- ============================================================
--  Mini System WMS - Script de inicializacao do PostgreSQL 17
-- ============================================================
--  Execute conectado como um superusuario (ex.: postgres).
--
--  Este arquivo tem DUAS partes:
--   (A) roda no banco "postgres" (cria usuario e banco)
--   (B) roda DENTRO do banco "wms_db" (concede privilegios no schema)
--
--  No PostgreSQL 15+ o schema "public" NAO da permissao de escrita
--  automatica a usuarios comuns, por isso a parte (B) e OBRIGATORIA
--  (sem ela o Hibernate falha com "permissao negada para esquema public").
--
--  Forma mais simples de rodar tudo (no PowerShell/terminal):
--      psql -U postgres -f init.sql
--  O comando \connect abaixo troca para o banco wms_db automaticamente.
-- ============================================================

-- ============================================================
--  PARTE (A) - conectado ao banco "postgres"
-- ============================================================

-- 1) Cria o usuario da aplicacao (ignora se ja existir)
DO
$$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'wms_user') THEN
        CREATE ROLE wms_user LOGIN PASSWORD 'mara3595';
    END IF;
END
$$;

-- 2) Cria o banco de dados com o wms_user como DONO.
--    Se o banco ja existir, este comando dara erro - pode ignorar,
--    mas rode o ALTER abaixo para garantir que o dono seja o wms_user.
CREATE DATABASE wms_db OWNER wms_user;

-- Se o banco ja existia com outro dono, torne o wms_user o dono:
ALTER DATABASE wms_db OWNER TO wms_user;

-- 3) Privilegios no banco
GRANT ALL PRIVILEGES ON DATABASE wms_db TO wms_user;

-- ============================================================
--  PARTE (B) - conecta no banco wms_db e libera o schema public
--  (ESSENCIAL no Postgres 15+). Com psql, o \connect abaixo faz isso.
-- ============================================================
\connect wms_db

-- Torna o wms_user dono do schema public (resolve "permissao negada")
ALTER SCHEMA public OWNER TO wms_user;

-- Concede uso e criacao no schema public ao wms_user
GRANT ALL ON SCHEMA public TO wms_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO wms_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO wms_user;

-- Garante os mesmos privilegios para objetos criados no futuro
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO wms_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO wms_user;
