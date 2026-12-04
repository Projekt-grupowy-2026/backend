#!/usr/bin/env bash
set -euo pipefail

psql -v ON_ERROR_STOP=1 \
  --username "$POSTGRES_USER" \
  --dbname "$POSTGRES_DB" \
  -v logistics_user="$LOGISTICS_DB_USER" \
  -v logistics_password="$LOGISTICS_DB_PASSWORD" \
  -v keycloak_user="$KEYCLOAK_DB_USER" \
  -v keycloak_password="$KEYCLOAK_DB_PASSWORD" <<'EOSQL'
CREATE EXTENSION IF NOT EXISTS postgis;

SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'logistics_user', :'logistics_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'logistics_user')\gexec

SELECT format('ALTER DATABASE %I OWNER TO %I', current_database(), :'logistics_user')\gexec
SELECT format('GRANT ALL ON SCHEMA public TO %I', :'logistics_user')\gexec

SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'keycloak_user', :'keycloak_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'keycloak_user')\gexec

SELECT format('CREATE DATABASE keycloak OWNER %I', :'keycloak_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'keycloak')\gexec
EOSQL
