#!/bin/sh
# Runs once, when the postgres container initialises an empty data directory.
# Creates the 14 databases and 28 roles (database/create_databases.sql), sets the role passwords from
# DM_DB_PASSWORD, and hands each database's public schema to its owner role. The services' Flyway
# migrations (run as dm_<svc>) then create the tables and grant DML to dm_<svc>_app.
set -eu

psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres -f /dm/create_databases.sql

for svc in identity customer catalog content pricing inventory order payment loyalty delivery review care notification audit; do
  psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres -v pw="$DM_DB_PASSWORD" -v owner="dm_$svc" -v app="dm_${svc}_app" <<'SQL'
ALTER ROLE :"owner" PASSWORD :'pw';
ALTER ROLE :"app" PASSWORD :'pw';
SQL
  psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "dm_$svc" -v owner="dm_$svc" -v app="dm_${svc}_app" <<'SQL'
ALTER SCHEMA public OWNER TO :"owner";
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO :"app";
SQL
done
echo "DM databases ready"
