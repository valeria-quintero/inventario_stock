<#
.SYNOPSIS
  Deja de publicar InventarioStock: apaga Tailscale Funnel y detiene los contenedores.

.PARAMETER BorrarDatos
  Ademas borra la base de datos de la demostracion (volumen de Docker). No se puede deshacer.
#>
[CmdletBinding()]
param([switch]$BorrarDatos)

$ErrorActionPreference = 'Continue'
$raiz = Split-Path -Parent $PSScriptRoot
Set-Location $raiz
$proyecto = 'inventariostock-funnel'

$cmd = Get-Command tailscale -ErrorAction SilentlyContinue
$tailscale = $null
if ($cmd) { $tailscale = $cmd.Source }
elseif (Test-Path "$env:ProgramFiles\Tailscale\tailscale.exe") { $tailscale = "$env:ProgramFiles\Tailscale\tailscale.exe" }

if ($tailscale) {
    Write-Host '== Apagando Funnel (la direccion publica deja de responder)' -ForegroundColor Cyan
    & $tailscale funnel reset
    if ($LASTEXITCODE -ne 0) { & $tailscale serve reset }
} else {
    Write-Host 'Tailscale no esta instalado: no hay Funnel que apagar.' -ForegroundColor Yellow
}

Write-Host '== Deteniendo contenedores' -ForegroundColor Cyan
if ($BorrarDatos) {
    docker compose -p $proyecto -f docker-compose.yml -f docker-compose.funnel.yml down -v
    Write-Host 'Base de datos de la demostracion borrada.'
} else {
    docker compose -p $proyecto -f docker-compose.yml -f docker-compose.funnel.yml down
    Write-Host 'Datos conservados (volumen de Docker). Para empezar de cero: scripts\detener-funnel.ps1 -BorrarDatos'
}
