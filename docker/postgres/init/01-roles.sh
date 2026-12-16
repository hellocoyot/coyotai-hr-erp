#!/bin/sh
# Runs once, when the database is first created.
set -e
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v owner_password="${HR_OWNER_PASSWORD:?}" -v app_password="${HR_APP_PASSWORD:?}" <<'SQL'
create role hr_owner login password :'owner_password' nosuperuser nocreatedb nocreaterole nobypassrls;
create role hr_app login password :'app_password' nosuperuser nocreatedb nocreaterole nobypassrls;
alter schema public owner to hr_owner;
SQL
