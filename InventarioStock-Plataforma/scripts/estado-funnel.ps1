<#
.SYNOPSIS
  Muestra si InventarioStock esta arriba y si Tailscale Funnel lo esta publicando.
#>
$ErrorActionPreference = 'Continue'
$raiz = Split-Path -Parent $PSScriptRoot
Set-Location $raiz
$proyecto = 'inventariostock-funnel'

Write-Host '== Contenedores' -ForegroundColor Cyan
docker compose -p $proyecto -f docker-compose.yml -f docker-compose.funnel.yml ps

$cmd = Get-Command tailscale -ErrorAction SilentlyContinue
$tailscale = $null
if ($cmd) { $tailscale = $cmd.Source }
elseif (Test-Path "$env:ProgramFiles\Tailscale\tailscale.exe") { $tailscale = "$env:ProgramFiles\Tailscale\tailscale.exe" }

Write-Host ''
Write-Host '== Tailscale Funnel' -ForegroundColor Cyan
if ($tailscale) { & $tailscale funnel status } else { Write-Host 'Tailscale no esta instalado.' }

Write-Host ''
Write-Host '== Respuesta local' -ForegroundColor Cyan
try {
    $r = Invoke-WebRequest -Uri 'http://127.0.0.1:8080/health' -UseBasicParsing -TimeoutSec 3
    Write-Host "http://127.0.0.1:8080/health -> $($r.StatusCode)"
} catch { Write-Host 'No responde en http://127.0.0.1:8080 (el sistema esta detenido).' -ForegroundColor Yellow }
