#!/usr/bin/env bash
# Démarre le backend en profil dev avec les identifiants PI-SPI lus dans infrastructure/.env.
# N'affiche jamais de valeur secrète. Accepte le format KEY=valeur ; tolère aussi l'ancien format libre
# (CLE=…, « URL API Business=… », ligne contenant l'URL Cognito).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="$HERE/.env"
[ -f "$ENV_FILE" ] || { echo "infrastructure/.env introuvable" >&2; exit 1; }

val() { grep -E "^$1[[:space:]]*=" "$ENV_FILE" | head -1 | cut -d= -f2- | tr -d '\r' | sed -E 's/^[[:space:]"]+|[[:space:]"]+$//g'; }

export PISPI_CLIENT_ID="$(val PISPI_CLIENT_ID)"
export PISPI_CLIENT_SECRET="$(val PISPI_CLIENT_SECRET)"
export PISPI_API_KEY="$(val PISPI_API_KEY)"; [ -n "$PISPI_API_KEY" ] || PISPI_API_KEY="$(val CLE)"
export PISPI_TOKEN_URL="$(val PISPI_TOKEN_URL)"
[ -n "$PISPI_TOKEN_URL" ] || PISPI_TOKEN_URL="$(grep -oE 'https://[^ "]+amazoncognito\.com/oauth2/token' "$ENV_FILE" | head -1)"
export PISPI_API_BASE_URL="$(val PISPI_API_BASE_URL)"
if [ -z "$PISPI_API_BASE_URL" ]; then
  b="$(val 'URL API Business')"; [ -n "$b" ] && PISPI_API_BASE_URL="${b%/}/v1"
fi

for k in PISPI_TOKEN_URL PISPI_API_BASE_URL PISPI_CLIENT_ID PISPI_CLIENT_SECRET PISPI_API_KEY; do
  if [ -n "${!k}" ]; then echo "$k : renseigné"; else echo "$k : ABSENT"; fi
done

cd "$HERE/../merchantpay-backend"
exec "$USERPROFILE/.tools/apache-maven-3.9.9/bin/mvn" -B -o -q spring-boot:run
