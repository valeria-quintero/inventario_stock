<#
.SYNOPSIS
  Ejecuta las pruebas de integracion (sesiones, roles, WebSocket, sincronizacion) contra la direccion
  publica de Tailscale Funnel, leyendo PUBLIC_URL y las contrasenas de .env.

.DESCRIPTION
  Para que sea una prueba "desde otra red" de verdad, ejecuta este script desde OTRO equipo con
  Node 22+ (copia la carpeta pruebas-integracion y pasa -Url y las contrasenas), o desde este equipo
  con el telefono en datos moviles como segunda prueba manual (ver la guia, seccion 7).

.EXAMPLE
  scripts\probar-publico.ps1
  scripts\probar-publico.ps1 -Url https://mi-equipo.mi-red.ts.net -AdminPassword xxx -VendedorPassword yyy
#>
[CmdletBinding()]
param(
    [string]$Url,
    [string]$AdminPassword,
    [string]$VendedorPassword
)
$ErrorActionPreference = 'Continue'
$raiz = Split-Path -Parent $PSScriptRoot

function Leer-Env([string]$clave) {
    $ruta = Join-Path $raiz '.env'
    if (-not (Test-Path $ruta)) { return '' }
    $m = [regex]::Match((Get-Content $ruta -Raw), "(?m)^$clave=(.*)$")
    if ($m.Success) { return $m.Groups[1].Value.Trim() } else { return '' }
}
if (-not $Url) { $Url = Leer-Env 'PUBLIC_URL' }
if (-not $AdminPassword) { $AdminPassword = Leer-Env 'ADMIN_PASSWORD' }
if (-not $VendedorPassword) { $VendedorPassword = Leer-Env 'VENDEDOR_PASSWORD' }
if (-not $Url -or $Url -notlike 'https://*') {
    Write-Host 'Falta la direccion publica HTTPS. Pasa -Url https://TU-EQUIPO.TU-RED.ts.net (o ejecuta antes scripts\iniciar-funnel.ps1).' -ForegroundColor Red
    exit 1
}
if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
    Write-Host 'Necesitas Node.js 22 o superior (https://nodejs.org).' -ForegroundColor Red
    exit 1
}

$env:BASE_URL = $Url.TrimEnd('/')
$env:ADMIN_PASSWORD = $AdminPassword
$env:VENDEDOR_PASSWORD = $VendedorPassword
Set-Location (Join-Path $raiz 'pruebas-integracion')
Write-Host "Probando $($env:BASE_URL) ..." -ForegroundColor Cyan
node --test --test-reporter=spec --test-concurrency=1
exit $LASTEXITCODE
