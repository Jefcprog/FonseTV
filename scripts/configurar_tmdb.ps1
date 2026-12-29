<#
.SYNOPSIS
    Envía tu clave API o URL de proxy TMDB, país e idioma español a Fonse TV por ADB.
    SOLO funciona en builds debug (en builds release AdbConfigReceiver tiene exported=false
    por seguridad; en release configura TMDB directamente desde Ajustes -> Fuente TMDB en el TV).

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
    throw "Debes indicar -TmdbApiKey (modo directo) o -TmdbProxyUrl (modo proxy)."
}

if (-not [string]::IsNullOrWhiteSpace($TmdbApiKey) -and -not [string]::IsNullOrWhiteSpace($TmdbProxyUrl)) {
    throw "Indica solo uno: -TmdbProxyUrl (modo proxy sin clave TMDB) o -TmdbApiKey (modo directo)."
}

$cmd = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($cmd) { $cmd.Source } else { Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { throw "No se encontró adb.exe." }

$target = "$TvIp`:5555"
& $adb connect $target | Out-Null
Start-Sleep -Seconds 1

# Verificar antes de enviar que Fonse TV esté instalado y sea un build debug
$pkgDump = (& $adb -s $target shell "dumpsys package com.minimaltv.launcher" 2>&1) -join "`n"
if ($pkgDump -notmatch "Package \[com\.minimaltv\.launcher\]") {
    Write-Error "Fonse TV (com.minimaltv.launcher) no está instalado en $target."
    exit 1
}

if ($pkgDump -notmatch "DEBUGGABLE") {
    Write-Warning "El paquete instalado en $target es un build RELEASE."
    Write-Warning "En release, AdbConfigReceiver tiene android:exported=false por seguridad y no acepta broadcasts externos."
    Write-Host "Configura tu clave TMDB o URL de proxy directamente desde el televisor:" -ForegroundColor Yellow
    Write-Host "  Fonse TV -> Ajustes -> Contenido en pantalla principal -> Configurar TMDB" -ForegroundColor Cyan
    exit 1
}

$broadcastArgs = @(
    "-s", $target, "shell", "am", "broadcast",
    "-a", "com.minimaltv.launcher.ACTION_CONFIGURE",
    "-n", "com.minimaltv.launcher/.data.prefs.AdbConfigReceiver",
    "--es", "region", $Region,
    "--es", "language", $Language
)
if (-not [string]::IsNullOrWhiteSpace($TmdbProxyUrl)) {
    $broadcastArgs += @("--es", "tmdb_proxy_url", $TmdbProxyUrl)
} else {
    $broadcastArgs += @("--es", "tmdb_api_key", $TmdbApiKey)
}

$out = (& $adb @broadcastArgs 2>&1) -join "`n"
if ($LASTEXITCODE -ne 0 -or $out -match "SecurityException|Permission Denial") {
    Write-Error "No se pudo entregar el broadcast a AdbConfigReceiver:`n$out"
    exit 1
}

Write-Host "Configuración enviada al build debug de Fonse TV ($Region / $Language)." -ForegroundColor Green
