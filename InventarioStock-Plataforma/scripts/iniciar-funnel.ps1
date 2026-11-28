<#
.SYNOPSIS
  Levanta InventarioStock en este equipo y lo publica en Internet con Tailscale Funnel (HTTPS).

.DESCRIPTION
  1. Comprueba Docker y Tailscale (no instala nada; si falta algo te dice que hacer).
  2. Lee TU dominio real de Tailscale (tailscale status --json -> Self.DNSName). No se inventa ni se escribe en el codigo.
  3. Crea .env con secretos aleatorios la primera vez (el archivo esta en .gitignore) y guarda PUBLIC_URL.
  4. Levanta los contenedores con docker-compose.funnel.yml (gateway solo en 127.0.0.1:8080).
  5. Activa Funnel en segundo plano: tailscale funnel --bg 8080.

  Es repetible: puedes ejecutarlo otra vez sin problema (recompila y vuelve a publicar).

.PARAMETER SoloLocal
  Levanta todo pero NO activa Funnel (para probar antes de publicar).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\iniciar-funnel.ps1
#>
[CmdletBinding()]
param(
    [switch]$SoloLocal,
    [int]$Puerto = 8080
)

# Nota: el texto de este script es ASCII a proposito (Windows PowerShell 5.1 lee los .ps1 sin BOM como ANSI).
$ErrorActionPreference = 'Continue'
$raiz = Split-Path -Parent $PSScriptRoot
Set-Location $raiz
$proyecto = 'inventariostock-funnel'
$compose = @('compose', '-p', $proyecto, '-f', 'docker-compose.yml', '-f', 'docker-compose.funnel.yml')

function Fallar([string]$mensaje) {
    Write-Host ""
    Write-Host "ERROR: $mensaje" -ForegroundColor Red
    exit 1
}
function Paso([string]$texto) { Write-Host ""; Write-Host "== $texto" -ForegroundColor Cyan }

# ------------------------------------------------------------------ 1. Docker
Paso 'Comprobando Docker'
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    Fallar 'Docker no esta instalado. Instala Docker Desktop (https://www.docker.com/products/docker-desktop/) y vuelve a ejecutar.'
}
docker info *> $null
if ($LASTEXITCODE -ne 0) { Fallar 'Docker Desktop no esta en ejecucion. Abrelo, espera a que diga "Engine running" y vuelve a ejecutar.' }

# ------------------------------------------------------------------ 2. Tailscale
$tailscale = $null
if (-not $SoloLocal) {
    Paso 'Comprobando Tailscale'
    $cmd = Get-Command tailscale -ErrorAction SilentlyContinue
    if ($cmd) { $tailscale = $cmd.Source }
    elseif (Test-Path "$env:ProgramFiles\Tailscale\tailscale.exe") { $tailscale = "$env:ProgramFiles\Tailscale\tailscale.exe" }
    if (-not $tailscale) {
        Fallar 'Tailscale no esta instalado. Sigue docs\DESPLIEGUE-TAILSCALE-FUNNEL.md (seccion 1) y vuelve a ejecutar. Para probar sin publicar: -SoloLocal'
    }
    $json = & $tailscale status --json 2>$null | Out-String
    try { $estado = $json | ConvertFrom-Json } catch { $estado = $null }
    if (-not $estado) { Fallar 'No pude leer el estado de Tailscale. Abre la aplicacion Tailscale y revisa que este conectada.' }
    if ($estado.BackendState -ne 'Running') {
        Fallar "Tailscale no esta conectado (estado: $($estado.BackendState)). Abre Tailscale e inicia sesion (o ejecuta: tailscale up) y vuelve a ejecutar."
    }
    $dominio = ([string]$estado.Self.DNSName).TrimEnd('.')
    if (-not $dominio) {
        Fallar 'Tu equipo no tiene nombre DNS de Tailscale. Activa MagicDNS y HTTPS Certificates en https://login.tailscale.com/admin/dns y vuelve a ejecutar.'
    }
    $publica = "https://$dominio"
    Write-Host "Dominio publico detectado: $publica"
}

# ------------------------------------------------------------------ 3. .env con secretos
Paso 'Preparando .env (secretos locales, fuera del repositorio)'
function Nuevo-Hex([int]$bytes) {
    $b = New-Object byte[] $bytes
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    return ([System.BitConverter]::ToString($b) -replace '-', '').ToLower()
}
function Nueva-Clave([int]$largo) {
    $letras = 'abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'
    $b = New-Object byte[] $largo
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    $s = ''
    foreach ($x in $b) { $s += $letras[$x % $letras.Length] }
    return $s
}
function Leer-Env([string]$texto, [string]$clave) {
    $m = [regex]::Match($texto, "(?m)^$clave=(.*)$")
    if ($m.Success) { return $m.Groups[1].Value.Trim() } else { return '' }
}
function Poner-Env([string]$texto, [string]$clave, [string]$valor) {
    if ([regex]::IsMatch($texto, "(?m)^$clave=")) {
        return [regex]::Replace($texto, "(?m)^$clave=.*$", { param($m) "$clave=$valor" })
    }
    return $texto.TrimEnd() + "`n$clave=$valor`n"
}

$rutaEnv = Join-Path $raiz '.env'
$nuevo = -not (Test-Path $rutaEnv)
if ($nuevo) { $texto = Get-Content (Join-Path $raiz '.env.example') -Raw } else { $texto = Get-Content $rutaEnv -Raw }

$mostrar = @{}
$generadores = [ordered]@{
    DB_PASSWORD       = { Nuevo-Hex 16 }
    JWT_SECRET        = { Nuevo-Hex 32 }
    INTERNAL_KEY      = { Nuevo-Hex 24 }
    ADMIN_PASSWORD    = { Nueva-Clave 14 }
    VENDEDOR_PASSWORD = { Nueva-Clave 14 }
}
foreach ($clave in $generadores.Keys) {
    $actual = Leer-Env $texto $clave
    # Vacio o valor de ejemplo ("cambia-...") = generar uno aleatorio.
    if ([string]::IsNullOrWhiteSpace($actual) -or $actual -like 'cambia-*') {
        $valor = & $generadores[$clave]
        $texto = Poner-Env $texto $clave $valor
        if ($clave -like '*PASSWORD' -and $clave -ne 'DB_PASSWORD') { $mostrar[$clave] = $valor }
    }
}
if (-not $SoloLocal) { $texto = Poner-Env $texto 'PUBLIC_URL' $publica }
elseif ([string]::IsNullOrWhiteSpace((Leer-Env $texto 'PUBLIC_URL'))) { $texto = Poner-Env $texto 'PUBLIC_URL' "http://localhost:$Puerto" }
[System.IO.File]::WriteAllText($rutaEnv, $texto, (New-Object System.Text.UTF8Encoding $false))
if ($nuevo) { Write-Host '.env creado con claves aleatorias.' } else { Write-Host '.env actualizado (se conservaron tus valores).' }

# ------------------------------------------------------------------ 4. Contenedores
Paso 'Levantando contenedores (la primera vez compila, tarda unos minutos)'
$ocupado = Get-NetTCPConnection -LocalPort $Puerto -State Listen -ErrorAction SilentlyContinue
if ($ocupado) {
    $dueno = docker ps --filter "publish=$Puerto" --format '{{.Names}} ({{.Label "com.docker.compose.project"}})' 2>$null
    if ($dueno -and ($dueno -notmatch $proyecto)) {
        Fallar "El puerto $Puerto lo usa otro stack de Docker: $dueno. Detenlo con 'docker compose down' en su carpeta y vuelve a ejecutar."
    }
}
& docker @compose up --build -d
if ($LASTEXITCODE -ne 0) { Fallar 'docker compose no pudo levantar los servicios (revisa el mensaje de arriba).' }

Paso 'Esperando a que el sistema responda'
$listo = $false
for ($i = 0; $i -lt 60 -and -not $listo; $i++) {
    try {
        $r = Invoke-WebRequest -Uri "http://127.0.0.1:$Puerto/api/auth/me" -UseBasicParsing -TimeoutSec 3 -ErrorAction Stop
    } catch {
        # 401 = el servicio de autenticacion esta arriba y rechaza (correcto). 502/503/conexion = aun arrancando.
        if ($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq 401) { $listo = $true }
    }
    if (-not $listo) { Start-Sleep -Seconds 3 }
}
if (-not $listo) { Fallar "El sistema no respondio a tiempo. Revisa: docker compose -p $proyecto logs --tail 50" }
Write-Host "Sistema local listo en http://127.0.0.1:$Puerto (solo accesible desde este equipo)."

# ------------------------------------------------------------------ 5. Funnel
if ($SoloLocal) {
    Write-Host ""
    Write-Host 'Modo -SoloLocal: Funnel NO se activo.' -ForegroundColor Yellow
} else {
    Paso 'Activando Tailscale Funnel en segundo plano'
    Write-Host 'Si Tailscale muestra un enlace (login.tailscale.com/f/funnel...), abrelo y aprueba Funnel: el comando espera hasta que lo hagas.' -ForegroundColor Yellow
    # Sin capturar la salida: asi los mensajes de Tailscale se ven en vivo.
    & $tailscale funnel --bg $Puerto
    if ($LASTEXITCODE -ne 0) {
        Write-Host 'Funnel no se pudo activar todavia. Casos habituales:' -ForegroundColor Yellow
        Write-Host '  - "Funnel is not enabled on your tailnet": abre el enlace que muestra el mensaje y aprueba Funnel para este equipo.'
        Write-Host '  - HTTPS desactivado: https://login.tailscale.com/admin/dns -> Enable HTTPS.'
        Write-Host '  Luego vuelve a ejecutar este script. Detalle: docs\DESPLIEGUE-TAILSCALE-FUNNEL.md (seccion 2).'
        exit 1
    }
    & $tailscale funnel status
}

# ------------------------------------------------------------------ resumen
Write-Host ""
Write-Host "==================================================================" -ForegroundColor Green
if (-not $SoloLocal) { Write-Host " Direccion publica : $publica" -ForegroundColor Green }
Write-Host " Local (este PC)   : http://127.0.0.1:$Puerto"
Write-Host " Usuarios          : admin  y  vendedor   (contrasenas en .env: ADMIN_PASSWORD / VENDEDOR_PASSWORD)"
if ($mostrar.Count -gt 0) {
    Write-Host ""
    Write-Host " Contrasenas generadas AHORA (guardalas; tambien estan en .env):" -ForegroundColor Yellow
    foreach ($k in $mostrar.Keys) { Write-Host ("   {0} = {1}" -f $k, $mostrar[$k]) }
}
Write-Host "=================================================================="
if (-not $SoloLocal) {
    Write-Host ""
    Write-Host "App Android (release) con esta direccion:"
    Write-Host "  .\gradlew assembleRelease -PINVENTARIO_BASE_URL=$publica/"
}
