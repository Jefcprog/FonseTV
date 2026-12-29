<#
.SYNOPSIS
    Instala Fonse TV en un TCL 55C6K (Google TV / Android 12) o TCL Android TV 9+,
    concede permisos de canales nativos, superposición y accesibilidad, y desactiva de forma
    segura y reversible el launcher de Google TV y PPV.

.EXAMPLE
    .\instalar_y_limpiar_tcl55c6k.ps1 -TvIp 192.168.100.2 -Region EC -Language es-MX -Debloat
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp,

    [string]$ApkPath = "",
    [string]$TmdbApiKey = "",
    [string]$TmdbProxyUrl = "",
    [string]$Region = "EC",
    [string]$Language = "es-MX",
    [switch]$Debloat
)

$ErrorActionPreference = "Stop"

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "No se encontró adb.exe. Instala Android SDK Platform-Tools o agrega adb al PATH."
}

$adb = Resolve-Adb
Write-Host "Usando ADB: $adb" -ForegroundColor Cyan

if ([string]::IsNullOrWhiteSpace($ApkPath)) {
    $root = Split-Path -Parent $PSScriptRoot
    $releaseApk = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
    $debugApk = Join-Path $root "app\build\outputs\apk\debug\app-debug.apk"
    if (Test-Path $releaseApk) {
        $ApkPath = $releaseApk
    } elseif (Test-Path $debugApk) {
        $ApkPath = $debugApk
    } else {
        throw "No se encontró el APK compilado. Compila primero el proyecto en Android Studio o con Gradle (assembleRelease / assembleDebug) o especifica -ApkPath."
    }
}

if (-not (Test-Path $ApkPath)) {
    throw "No existe el APK en: $ApkPath"
}

$target = "$TvIp`:5555"
Write-Host "`n[1/5] Conectando al TCL 55C6K en $target..." -ForegroundColor Yellow
Write-Host "      (Si aparece el aviso '¿Permitir depuración USB?' en la TV, acéptalo con el mando)" -ForegroundColor DarkGray
& $adb connect $target
Start-Sleep -Seconds 2

# Respaldo previo de paquetes habilitados
$backupFile = Join-Path $PSScriptRoot "backup_paquetes_tcl55c6k.txt"
Write-Host "`n[2/5] Guardando respaldo de paquetes actuales en $backupFile..." -ForegroundColor Yellow
& $adb -s $target shell pm list packages -e | Out-File -FilePath $backupFile -Encoding utf8

# Instalación del launcher propio
Write-Host "`n[3/5] Instalando Fonse TV ($ApkPath)..." -ForegroundColor Yellow
& $adb -s $target install -r "$ApkPath"
if ($LASTEXITCODE -ne 0) { throw "Falló la instalación del APK." }

# Conceder permisos de Seguir viendo, superposición y atajo del control remoto
Write-Host "`n[4/5] Concediendo permisos de Fonse TV (Seguir viendo, superposición y atajo remoto)..." -ForegroundColor Yellow
& $adb -s $target shell pm grant com.minimaltv.launcher android.permission.READ_TV_LISTINGS
& $adb -s $target shell appops set com.minimaltv.launcher SYSTEM_ALERT_WINDOW allow
$a11ySvc = "com.minimaltv.launcher/com.minimaltv.launcher.overlay.RemoteShortcutAccessibilityService"
$currentA11y = (& $adb -s $target shell settings get secure enabled_accessibility_services).Trim()
if ([string]::IsNullOrWhiteSpace($currentA11y) -or $currentA11y -eq "null") {
    $newA11y = $a11ySvc
} elseif ($currentA11y -notmatch [regex]::Escape($a11ySvc)) {
    $newA11y = "$currentA11y`:$a11ySvc"
} else {
    $newA11y = $currentA11y
}
& $adb -s $target shell settings put secure enabled_accessibility_services "$newA11y"
& $adb -s $target shell settings put secure accessibility_enabled 1
& $adb -s $target shell cmd notification allow_listener com.minimaltv.launcher/com.minimaltv.launcher.data.media.FonseMediaListenerService 2>$null
& $adb -s $target shell settings put secure enabled_notification_listeners com.minimaltv.launcher/com.minimaltv.launcher.data.media.FonseMediaListenerService 2>$null
# Proteger Spotify para reproducción en segundo plano sin cierres por ahorro de batería/RAM
& $adb -s $target shell dumpsys deviceidle whitelist +com.spotify.tv.android 2>$null
& $adb -s $target shell appops set com.spotify.tv.android RUN_IN_BACKGROUND allow 2>$null
& $adb -s $target shell appops set com.spotify.tv.android RUN_ANY_IN_BACKGROUND allow 2>$null
& $adb -s $target shell appops set com.spotify.tv.android SYSTEM_ALERT_WINDOW ignore 2>$null
# Evitar que los juegos instalados pausen Spotify al iniciarse
$userPkgs = (& $adb -s $target shell pm list packages -3) -replace "^package:", "" | ForEach-Object { $_.Trim() }
foreach ($up in $userPkgs) {
    if ($up -and $up -notmatch 'netflix|amazon|disney|wbd|hbo|crunchyroll|youtube|spotify|directv|minimaltv|apple|plex|jellyfin|stremio|kodi|twitch|vix|mubi|paramount') {
        & $adb -s $target shell appops set $up TAKE_AUDIO_FOCUS ignore 2>$null
    }
}

# Configurar TMDB solo si el APK instalado es debug (en release AdbConfigReceiver tiene exported=false)
$pkgDump = (& $adb -s $target shell "dumpsys package com.minimaltv.launcher" 2>&1) -join "`n"
if ($pkgDump -match "DEBUGGABLE") {
    $broadcastArgs = @("-s", $target, "shell", "am", "broadcast", "-a", "com.minimaltv.launcher.ACTION_CONFIGURE", "-n", "com.minimaltv.launcher/.data.prefs.AdbConfigReceiver", "--es", "region", $Region, "--es", "language", $Language)
    if (-not [string]::IsNullOrWhiteSpace($TmdbProxyUrl)) {
        $broadcastArgs += @("--es", "tmdb_proxy_url", $TmdbProxyUrl)
    } elseif (-not [string]::IsNullOrWhiteSpace($TmdbApiKey)) {
        $broadcastArgs += @("--es", "tmdb_api_key", $TmdbApiKey)
    }
    & $adb @broadcastArgs | Out-Null
} elseif (-not [string]::IsNullOrWhiteSpace($TmdbApiKey) -or -not [string]::IsNullOrWhiteSpace($TmdbProxyUrl)) {
    Write-Warning "El APK instalado es RELEASE: AdbConfigReceiver está desactivado externamente (exported=false)."
    Write-Warning "Configura tu clave TMDB o URL de proxy desde Fonse TV -> Ajustes -> Configurar TMDB."
}

# Debloat seguro y reversible (NUNCA toca drivers de imagen AiPQ, HDMI 2.1, 144 Hz, Wi-Fi, Bluetooth, DRM ni Chromecast)
if ($Debloat) {
    Write-Host "`n[5/5] Limpiando Google TV (PPV/anuncios) y estableciendo Fonse TV como pantalla principal..." -ForegroundColor Yellow

    $installedPackages = (& $adb -s $target shell pm list packages) -replace "^package:", "" | ForEach-Object { $_.Trim() }

    # Lista conservadora 100% segura y reversible (conserva Android TV Core / Chromecast Built-in intactos)
    $safeToDisable = @(
        "com.google.android.apps.tv.launcherx",          # Launcher por defecto de Google TV (anuncios + PPV)
        "com.google.android.tvlauncher",                 # Launcher por defecto de Android TV 9/10/11
        "com.google.android.leanbacklauncher",           # Launcher heredado Leanback
        "com.google.android.videos",                     # Google TV / Play Películas (tienda PPV)
        "com.tcl.tvplus",                                # TCL Channel / canales FAST con anuncios
        "com.tcl.channel",                               # Canal promocional TCL
        "com.tcl.tv.tclhome_passive",                    # Servicio pasivo TCL Home
        "com.tcl.waterfall.overseas",                    # Pantalla promocional TCL Waterfall
        "com.tcl.partnercustomizer",                     # Pantalla T-Key de TCL (reemplazada por control flotante de música)
        "com.tcl.appcenter",                             # Tienda duplicada de TCL
        "com.tcl.appmarket2"                             # Tienda duplicada de TCL (App Market)
    )

    foreach ($pkg in $safeToDisable) {
        if ($installedPackages -contains $pkg) {
            Write-Host "  Desactivando $pkg..." -ForegroundColor Gray
            & $adb -s $target shell pm disable-user --user 0 $pkg
        } else {
            Write-Host "  Omitido (no presente): $pkg" -ForegroundColor DarkGray
        }
    }

    Write-Host "  Estableciendo Fonse TV como launcher predeterminado..." -ForegroundColor Green
    & $adb -s $target shell cmd package set-home-activity com.minimaltv.launcher/.MainActivity
    & $adb -s $target shell am start -n com.minimaltv.launcher/.MainActivity
} else {
    Write-Host "`n[5/5] Modo prueba: Fonse TV instalado SIN desactivar Google TV todavía." -ForegroundColor Green
    Write-Host "      Ábrelo primero para probarlo. Cuando estés listo para reemplazar Google TV," -ForegroundColor Green
    Write-Host "      vuelve a ejecutar este script añadiendo el parámetro -Debloat." -ForegroundColor Green
    & $adb -s $target shell am start -n com.minimaltv.launcher/.MainActivity
}

Write-Host "`n¡Listo! Fonse TV está activo en tu TCL." -ForegroundColor Cyan
