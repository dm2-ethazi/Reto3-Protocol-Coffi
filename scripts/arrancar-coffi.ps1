# Arranca el núcleo del Anuario (PostgreSQL 16 + BaseX 11 + API) en este PC.
#
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\arrancar-coffi.ps1
#
# Es idempotente: si ya está todo levantado, `docker compose up -d` no cambia nada.
# Se ejecuta al iniciar sesión desde la carpeta Inicio (ver scripts\arrancar-coffi.cmd).

$ErrorActionPreference = 'Stop'
$proyecto = Split-Path -Parent $PSScriptRoot
Set-Location $proyecto

$logDir = Join-Path $proyecto 'data\logs'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
$log = Join-Path $logDir 'arranque-pc.log'

function Escribir([string]$texto) {
    $linea = "$(Get-Date -Format 'yyyy-MM-ddTHH:mm:ssK') $texto"
    Add-Content -Path $log -Value $linea -Encoding utf8
    Write-Host $linea
}

function DockerListo {
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = $anterior
    return ($codigo -eq 0)
}

function AgenteVivo {
    # Solo cuenta el agente del relevo, no otro proceso bun del equipo.
    $procesos = Get-CimInstance Win32_Process -Filter "Name = 'bun.exe'" -ErrorAction SilentlyContinue
    return [bool]($procesos | Where-Object { $_.CommandLine -like '*relay*agent.js*' })
}

function IniciarAccesoPublico {
    # Esta red bloquea el puerto 7844 que exige Cloudflare Tunnel, así que la API
    # se publica por el relevo de relay/: WebSocket saliente al 443. Ver README.
    $urlFile = Join-Path $proyecto 'data\relay-public.txt'
    if (-not (Test-Path $urlFile)) {
        Escribir 'AVISO: falta data\relay-public.txt; ejecuta scripts\desplegar-relay.sh.'
        return
    }
    $base = (Get-Content -Path $urlFile -Raw).Trim()

    if (-not (AgenteVivo)) {
        $script = Join-Path $proyecto 'scripts\relay-coffi.ps1'
        if (-not (Test-Path $script)) {
            Escribir 'AVISO: falta scripts\relay-coffi.ps1; la API queda solo en localhost.'
            return
        }
        Escribir 'Arrancando el agente del relevo (fuera de Compose)...'
        $argumentos = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$script`""
        Start-Process -FilePath 'powershell.exe' -ArgumentList $argumentos -WindowStyle Hidden | Out-Null
    }

    $limite = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $limite) {
        try {
            $estado = Invoke-RestMethod -Uri "$base/__status" -TimeoutSec 5
            if ($estado.agente_conectado) {
                Escribir "API pública: $base"
                Escribir "Health público: $base/health"
                return
            }
        } catch {
            # El relevo aún no responde: se reintenta.
        }
        Start-Sleep -Seconds 3
    }
    Escribir "AVISO: el relevo no confirma el agente; revisa data\logs\relay.log ($base)."
}

Escribir 'Arranque del Anuario Digital de Hogwarts'

if (-not (DockerListo)) {
    $docker = 'C:\Program Files\Docker\Docker\Docker Desktop.exe'
    if (Test-Path $docker) {
        Escribir 'Iniciando Docker Desktop...'
        Start-Process -FilePath $docker | Out-Null
    } else {
        Escribir 'AVISO: no se encuentra Docker Desktop; hace falta para las bases y la API.'
        exit 1
    }

    $limite = (Get-Date).AddMinutes(6)
    while (-not (DockerListo)) {
        if ((Get-Date) -gt $limite) {
            Escribir 'ERROR: Docker no respondió en 6 minutos.'
            exit 1
        }
        Start-Sleep -Seconds 5
    }
}

Escribir 'Motor de Docker listo. Levantando servicios...'
# docker escribe su progreso por stderr: sin esto PowerShell lo trata como error fatal.
$anterior = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$salida = & docker compose up -d --remove-orphans 2>&1 | Out-String
$codigo = $LASTEXITCODE
$ErrorActionPreference = $anterior
foreach ($linea in ($salida -split "`n")) {
    if ($linea.Trim()) { Escribir $linea.Trim() }
}
if ($codigo -ne 0) {
    Escribir "ERROR: docker compose up ha fallado (código $codigo)."
    exit $codigo
}

# Espera a que /health conteste (hasta 3 minutos tras un reinicio del equipo).
$limite = (Get-Date).AddMinutes(3)
while ((Get-Date) -lt $limite) {
    try {
        $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8000/health' -TimeoutSec 5
        Escribir "API en pie: estado=$($r.estado) version=$($r.version)"
        IniciarAccesoPublico
        exit 0
    } catch {
        Start-Sleep -Seconds 5
    }
}

Escribir 'AVISO: la API aún no responde en http://127.0.0.1:8000/health (revisa docker compose logs).'
exit 0
