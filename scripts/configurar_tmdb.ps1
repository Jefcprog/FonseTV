<#
.SYNOPSIS
    Envía tu clave API o URL de proxy TMDB, país e idioma español a Fonse TV por ADB
    (solo en builds debug; en release configura TMDB desde Ajustes en pantalla).

.EXAMPLE
    .\configurar_tmdb.ps1 -TvIp 192.168.100.2 -TmdbProxyUrl "https://mi-proxy.workers.dev/3" -Region EC -Language es-MX
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp,

    [string]$TmdbApiKey = "",
    [string]$TmdbProxyUrl = "",
    [string]$Region = "EC",
    [string]$Language = "es-MX"
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($TmdbApiKey) -and [string]::IsNullOrWhiteSpace($TmdbProxyUrl)) {
    throw "Debes indicar -TmdbApiKey o -TmdbProxyUrl."
}

$cmd = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($cmd) { $cmd.Source } else { Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { throw "No se encontró adb.exe." }

$target = "$TvIp`:5555"
& $adb connect $target
Start-Sleep -Seconds 1

$broadcastArgs = @(
    "-s", $target, "shell", "am", "broadcast",
    "-a", "com.minimaltv.launcher.ACTION_CONFIGURE",
    "-n", "com.minimaltv.launcher/.data.prefs.AdbConfigReceiver",
    "--es", "region", $Region,
    "--es", "language", $Language
)
if (-not [string]::IsNullOrWhiteSpace($TmdbApiKey)) {
    $broadcastArgs += @("--es", "tmdb_api_key", $TmdbApiKey)
}
if (-not [string]::IsNullOrWhiteSpace($TmdbProxyUrl)) {
    $broadcastArgs += @("--es", "tmdb_proxy_url", $TmdbProxyUrl)
}
& $adb @broadcastArgs

Write-Host "Configuración enviada a Fonse TV ($Region / $Language)." -ForegroundColor Green
