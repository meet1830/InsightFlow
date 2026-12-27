-- Local demo and disposable tests only. Runs on both new and existing volumes.
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'insightflow_app') THEN
        CREATE ROLE insightflow_app LOGIN PASSWORD 'demo-app';
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'analytics_owner') THEN
        CREATE ROLE analytics_owner NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'analytics_reader') THEN
        CREATE ROLE analytics_reader LOGIN PASSWORD 'demo-reader';
    END IF;
END $$;

REVOKE ALL ON DATABASE insightflow FROM PUBLIC;
GRANT CONNECT ON DATABASE insightflow TO insightflow_app;
GRANT USAGE, CREATE ON SCHEMA public TO insightflow_app;
-- Existing Flyway installations originally ran as the container administrator.
ALTER TABLE IF EXISTS public.membership OWNER TO insightflow_app;
ALTER TABLE IF EXISTS public.flyway_schema_history OWNER TO insightflow_app;
COMMIT;

SELECT 'CREATE DATABASE insightflow_analytics OWNER analytics_owner'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'insightflow_analytics')
\gexec
REVOKE ALL ON DATABASE insightflow_analytics FROM PUBLIC;
GRANT CONNECT ON DATABASE insightflow_analytics TO analytics_reader;
\connect insightflow_analytics
BEGIN;
SET LOCAL ROLE analytics_owner;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO analytics_reader;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO analytics_reader;
\if :{?rebuild}
\else
    \set rebuild false
\endif
\if :rebuild
    DROP TABLE returns, payments, order_items, orders, products, categories, customers, regions;
\endif
SELECT to_regclass('public.orders') IS NULL AS initialize
\gset
\if :initialize
    \i /fixtures/V2.sql
\else
    DO $$
    BEGIN
        IF NOT EXISTS (SELECT FROM information_schema.columns
                       WHERE table_schema='public' AND table_name='orders' AND column_name='created_at') THEN
            RAISE EXCEPTION 'Old analytics seed detected. See README Analytics demo for the explicit analytics-only rebuild.';
        END IF;
    END $$;
\endif
GRANT SELECT ON ALL TABLES IN SCHEMA public TO analytics_reader;
COMMIT;
