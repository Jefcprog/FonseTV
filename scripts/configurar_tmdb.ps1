<#
.SYNOPSIS
    Envía tu clave API de TMDB, país e idioma español a MinimalTV por Wi-Fi (ADB)
    para no tener que escribir con el mando a distancia.

.EXAMPLE
    .\configurar_tmdb.ps1 -TvIp 192.168.1.50 -TmdbApiKey "TU_CLAVE" -Region CO -Language es-MX
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp,

    [Parameter(Mandatory = $true)]
    [string]$TmdbApiKey,

    [string]$Region = "CO",
    [string]$Language = "es-MX"
)

$ErrorActionPreference = "Stop"

$cmd = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($cmd) { $cmd.Source } else { Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { throw "No se encontró adb.exe." }

$target = "$TvIp`:5555"
& $adb connect $target
Start-Sleep -Seconds 1

& $adb -s $target shell am broadcast `
    -a com.minimaltv.launcher.ACTION_CONFIGURE `
    -n com.minimaltv.launcher/.data.prefs.AdbConfigReceiver `
    --es tmdb_api_key $TmdbApiKey `
    --es region $Region `
    --es language $Language

Write-Host "Configuración enviada a MinimalTV ($Region / $Language)." -ForegroundColor Green
