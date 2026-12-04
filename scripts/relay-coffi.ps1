# Mantiene vivo el agente del relevo (relay/agent.js) que publica la API por
# https://coffi-relay.coffi-anuario.workers.dev sobre el puerto 443.
#
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\relay-coffi.ps1
#
# El agente ya reconecta solo si se cae el WebSocket; este bucle lo relanza si
# el proceso muere. Se arranca desde scripts\arrancar-coffi.ps1.

$ErrorActionPreference = 'Continue'
$proyecto = Split-Path -Parent $PSScriptRoot
Set-Location $proyecto

$bun = Join-Path $proyecto 'tools\bun.exe'
$agente = Join-Path $proyecto 'relay\agent.js'
$logDir = Join-Path $proyecto 'data\logs'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
$log = Join-Path $logDir 'relay.log'
$errores = Join-Path $logDir 'relay-error.log'

if (-not (Test-Path $bun)) {
    Add-Content -Path $log -Value "$(Get-Date -Format 'yyyy-MM-ddTHH:mm:ssK') AVISO: falta tools\bun.exe" -Encoding utf8
    exit 1
}
if (-not (Test-Path $agente)) {
    Add-Content -Path $log -Value "$(Get-Date -Format 'yyyy-MM-ddTHH:mm:ssK') AVISO: falta relay\agent.js" -Encoding utf8
    exit 1
}

while ($true) {
    # Ruta relativa: -ArgumentList no entrecomilla y el proyecto tiene un espacio.
    $proceso = Start-Process -FilePath $bun -ArgumentList 'relay\agent.js' `
        -WorkingDirectory $proyecto `
        -RedirectStandardOutput $log -RedirectStandardError $errores `
        -WindowStyle Hidden -PassThru
    Wait-Process -Id $proceso.Id -ErrorAction SilentlyContinue
    Add-Content -Path $log -Value "$(Get-Date -Format 'yyyy-MM-ddTHH:mm:ssK') el agente terminó; se relanza en 3 s" -Encoding utf8
    Start-Sleep -Seconds 3
}
