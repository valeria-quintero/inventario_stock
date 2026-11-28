#!/usr/bin/env bash
# Genera un certificado autofirmado (1 anio) en deploy/certs/ para probar HTTPS en local.
set -euo pipefail
DIR="$(cd "$(dirname "$0")/.." && pwd)/deploy/certs"
mkdir -p "$DIR"
openssl req -x509 -nodes -newkey rsa:2048 -days 365 \
  -keyout "$DIR/inventariostock.key" -out "$DIR/inventariostock.crt" \
  -subj "/CN=localhost/O=InventarioStock" \
  -addext "subjectAltName=DNS:localhost,IP:127.0.0.1"
chmod 600 "$DIR/inventariostock.key"
echo "Certificado creado en $DIR"
