<#
.SYNOPSIS
  Enciende o apaga Adminer, un visor web de PostgreSQL accesible solo desde este equipo (http://127.0.0.1:8081).
#>
param([switch]$Apagar, [switch]$Local)
$ErrorActionPreference = 'Continue'
Set-Location (Split-Path -Parent $PSScriptRoot)
if ($Local) { $proyecto = 'inventariostock-plataforma'; $base = @('-f', 'docker-compose.yml') }
else { $proyecto = 'inventariostock-funnel'; $base = @('-f', 'docker-compose.yml', '-f', 'docker-compose.funnel.yml') }
$c = @('compose', '-p', $proyecto) + $base + @('-f', 'docker-compose.adminer.yml')
if ($Apagar) { docker @c rm -sf adminer; exit }
docker @c up -d adminer
if ($LASTEXITCODE -ne 0) { Write-Host 'No se pudo iniciar Adminer.' -ForegroundColor Red; exit 1 }
Write-Host ''
Write-Host 'Adminer: http://127.0.0.1:8081   (solo este equipo)' -ForegroundColor Green
Write-Host '  Sistema   : PostgreSQL'
Write-Host '  Servidor  : postgres'
Write-Host '  Usuario   : inventario'
Write-Host '  Contrasena: DB_PASSWORD de tu archivo .env  (modo -Local: inventario_pass)'
Write-Host '  Base      : inventario_db  (tablas: productos, movimientos)   |   auth_db (usuarios, sesiones)'
Write-Host 'Apagar: scripts\adminer.ps1 -Apagar'
