#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  --set=migration_password="$DB_MIGRATION_PASSWORD" --set=runtime_password="$DB_PASSWORD" <<'SQL'
CREATE ROLE hrerp_migrator LOGIN PASSWORD :'migration_password' NOSUPERUSER NOBYPASSRLS;
CREATE ROLE hrerp_app LOGIN PASSWORD :'runtime_password' NOSUPERUSER NOBYPASSRLS;
GRANT ALL ON SCHEMA public TO hrerp_migrator;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
SQL
