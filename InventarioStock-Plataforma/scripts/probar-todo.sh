#!/usr/bin/env bash
# Levanta el stack, espera a que responda y corre TODAS las pruebas que no necesitan Android:
#   1) base de datos (db/pruebas)  2) integracion front<->back  3) pruebas del cliente web
# Uso:  ./scripts/probar-todo.sh          (necesita Docker y Node 20+)
set -uo pipefail
cd "$(dirname "$0")/.."
BASE_URL="${BASE_URL:-http://localhost:8080}"
RES=0

echo "== Levantando servicios =="
docker compose up --build -d || { echo "No se pudo levantar Docker Compose"; exit 1; }

echo "== Esperando al gateway y al login ($BASE_URL) =="
for i in $(seq 1 60); do
  code=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE_URL/auth/login" \
         -H 'Content-Type: application/json' -d '{"usuario":"admin","password":"admin1234"}' || true)
  [ "$code" = "200" ] && break
  sleep 3
  [ "$i" = "60" ] && { echo "El login no respondio 200 (ultimo codigo: $code). Revisa: docker compose logs"; exit 1; }
done
echo "Listo."

echo "== 1/3 Pruebas de base de datos =="
for f in db/pruebas/0[1-4]_*.sql; do
  echo "-- $f"
  docker compose exec -T postgres psql -U inventario -d postgres -v ON_ERROR_STOP=0 -f - < "$f" || RES=1
done

echo "== 2/3 Pruebas de integracion front<->back =="
(cd pruebas-integracion && BASE_URL="$BASE_URL" npm test) || RES=1

echo "== 3/3 Pruebas del cliente web =="
(cd pruebas-front && npm install --no-audit --no-fund >/dev/null && npm test) || RES=1

[ "$RES" = "0" ] && echo "TODO OK" || echo "HAY FALLAS: revisa la salida de arriba"
exit $RES
