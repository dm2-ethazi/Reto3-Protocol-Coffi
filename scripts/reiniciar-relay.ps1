# Reinicia el agente del relevo (útil tras editar scripts).
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\reiniciar-relay.ps1

$ErrorActionPreference = 'SilentlyContinue'
$proyecto = Split-Path -Parent $PSScriptRoot
Set-Location $proyecto

foreach ($x in (Get-CimInstance Win32_Process -Filter "Name = 'powershell.exe'")) {
    if ($x.CommandLine -like '*relay-coffi.ps1*') { Stop-Process -Id $x.ProcessId -Force }
}
foreach ($x in (Get-CimInstance Win32_Process -Filter "Name = 'bun.exe'")) {
    if ($x.CommandLine -like '*relay*agent.js*') { Stop-Process -Id $x.ProcessId -Force }
}
Start-Sleep -Seconds 2

Start-Process -FilePath 'powershell.exe' `
    -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-WindowStyle', 'Hidden', '-File', 'scripts\relay-coffi.ps1' `
    -WindowStyle Hidden

$limite = (Get-Date).AddSeconds(60)
$base = (Get-Content -Path (Join-Path $proyecto 'data\relay-public.txt') -Raw).Trim()
while ((Get-Date) -lt $limite) {
    try {
        $estado = Invoke-RestMethod -Uri "$base/__status" -TimeoutSec 5
        if ($estado.agente_conectado) { Write-Host "Agente conectado: $base"; exit 0 }
    } catch { }
    Start-Sleep -Seconds 2
}
Write-Host 'AVISO: el agente no conectó; revisa data\logs\relay.log'
exit 1
