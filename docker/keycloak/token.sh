#!/bin/sh
set -eu
username="${1:-dispatcher1}"
client_id="${2:-frontend-web}"
response=$(curl -fsS "${KEYCLOAK_HOSTNAME:-http://localhost:8280}/realms/logistics/protocol/openid-connect/token" \
  -d grant_type=password \
  -d "client_id=${client_id}" \
  -d scope=openid \
  -d "username=${username}" \
  -d "password=${username}")
token=$(printf '%s' "$response" | jq -r '.access_token // empty')
[ -n "$token" ] || { echo "No access token in the Keycloak response" >&2; exit 1; }
printf '%s\n' "$token"
