CREATE ROLE hrerp_migrator LOGIN PASSWORD 'test-migration-only' NOSUPERUSER NOBYPASSRLS;
CREATE ROLE hrerp_app LOGIN PASSWORD 'test-runtime-only' NOSUPERUSER NOBYPASSRLS;
GRANT ALL ON SCHEMA public TO hrerp_migrator;
