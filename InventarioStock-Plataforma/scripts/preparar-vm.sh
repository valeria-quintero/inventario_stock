#!/usr/bin/env bash
# Prepara una VM Ubuntu/Debian nueva (AWS EC2, Azure, Oracle, VPS) y levanta InventarioStock con HTTPS.
# Uso (desde la carpeta del proyecto, ya copiada a la VM):
#   sudo ./scripts/preparar-vm.sh inventario.midominio.com
# Antes: el dominio debe apuntar a la IP publica de la VM y el firewall del proveedor debe
# permitir 22, 80 y 443 (no abras el 8080).
set -euo pipefail
DOMINIO="${1:?Uso: sudo ./scripts/preparar-vm.sh tu-dominio.com}"
cd "$(dirname "$0")/.."

if ! command -v docker >/dev/null 2>&1; then
  echo "== Instalando Docker =="
  curl -fsSL https://get.docker.com | sh
fi

if [ ! -f .env ]; then
  echo "== Creando .env con claves aleatorias =="
  cp .env.example .env
  sed -i "s|^DB_PASSWORD=.*|DB_PASSWORD=$(openssl rand -hex 12)|" .env
  sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 32)|" .env
  echo "Revisa .env y cambia ADMIN_PASSWORD / VENDEDOR_PASSWORD si aparecen ahi."
fi

echo "== Levantando servicios en https://$DOMINIO =="
export DOMINIO
docker compose -f docker-compose.yml -f deploy/docker-compose.nube.yml up --build -d
echo "Listo. Abre https://$DOMINIO (el certificado puede tardar un minuto en emitirse)."
