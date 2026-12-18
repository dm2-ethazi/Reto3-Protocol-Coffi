# Publica la API por un Cloudflare Quick Tunnel (contrato §2.1 y §3.3).
#
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\tunel-coffi.ps1
#
# Corre en el anfitrión, fuera de Compose, y solo apunta a http://127.0.0.1:8000:
# PostgreSQL (5432) y BaseX (8984) no se publican. No pide cuenta, dominio ni tarjeta.
# Guarda la URL en data\tunel-url.txt mientras cloudflared y el PC sigan encendidos.
# Si cloudflared se cae, el bucle lo vuelve a levantar y reescribe la URL.

$ErrorActionPreference = 'Stop'
$proyecto = Split-Path -Parent $PSScriptRoot
Set-Location $proyecto

$exe = Join-Path $proyecto 'tools\cloudflared.exe'
$logDir = Join-Path $proyecto 'data\logs'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
$log = Join-Path $logDir 'tunel.log'
$urlFile = Join-Path $proyecto 'data\tunel-url.txt'
$registro = Join-Path $logDir 'arranque-pc.log'

function Escribir([string]$texto) {
    $linea = "$(Get-Date -Format 'yyyy-MM-ddTHH:mm:ssK') $texto"
    Add-Content -Path $registro -Value $linea -Encoding utf8
    Write-Host $linea
}

if (-not (Test-Path $exe)) {
    Escribir 'AVISO: falta tools\cloudflared.exe; no se puede abrir el túnel.'
    exit 1
}

Escribir 'Cloudflare Quick Tunnel: publicando http://127.0.0.1:8000'

# Cloudflare Tunnel solo admite el puerto 7844: QUIC lo usa por UDP y HTTP/2 por TCP.
# Se prueban los dos para funcionar también en redes que bloquean uno de ellos.
$protocolos = @('quic', 'http2')
$intento = 0

while ($true) {
    $protocolo = $protocolos[$intento % $protocolos.Count]
    $intento++
    Escribir "Intento de túnel con protocolo $protocolo"
    # Sin conexión no hay URL válida: no se deja publicada la de un intento anterior.
    Remove-Item $urlFile -Force -ErrorAction SilentlyContinue
    Remove-Item $log -Force -ErrorAction SilentlyContinue
    $proceso = Start-Process -FilePath $exe `
        -ArgumentList 'tunnel', '--url', 'http://127.0.0.1:8000', '--no-autoupdate', '--protocol', $protocolo `
        -RedirectStandardError $log -RedirectStandardOutput "$log.out" `
        -WindowStyle Hidden -PassThru

    $url = $null
    $limite = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $limite) {
        Start-Sleep -Seconds 2
        if (Test-Path $log) {
            $texto = Get-Content -Path $log -Raw -ErrorAction SilentlyContinue
            # El banner con la URL aparece antes de conectar: solo vale si el túnel
            # ya está registrado en el borde; si no, la URL daría un 530.
            if ($texto -match 'Registered tunnel connection' -and
                $texto -match 'https://[a-z0-9-]+\.trycloudflare\.com') {
                $url = $Matches[0]
                break
            }
        }
        if ($proceso.HasExited) { break }
    }

    if ($url) {
        [System.IO.File]::WriteAllText($urlFile, $url)
        Escribir "Túnel público de la API: $url"
        Escribir "Health por el túnel: $url/health"
    } else {
        if (Test-Path $log) {
            $texto = Get-Content -Path $log -Raw -ErrorAction SilentlyContinue
            if ($texto -match '7844') {
                Escribir 'AVISO: la red bloquea el puerto 7844 (QUIC y HTTP/2); el túnel no puede registrarse.'
            }
        }
        Escribir 'AVISO: cloudflared no publicó una URL; se reintenta en 5 s.'
    }

    Wait-Process -Id $proceso.Id -ErrorAction SilentlyContinue
    Start-Sleep -Seconds 5
}
