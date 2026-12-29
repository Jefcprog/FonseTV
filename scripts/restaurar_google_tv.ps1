<#
.SYNOPSIS
    Restaura Google TV original en el TCL 55C6K (100% reversible).

.EXAMPLE
    .\restaurar_google_tv.ps1 -TvIp 192.168.1.50
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp
)

$ErrorActionPreference = "Stop"

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "No se encontró adb.exe."
}

$adb = Resolve-Adb
$target = "$TvIp`:5555"

Write-Host "Conectando a $target..." -ForegroundColor Yellow
& $adb connect $target
Start-Sleep -Seconds 2

$packagesToRestore = @(
    "com.google.android.apps.tv.launcherx",
    "com.google.android.tvlauncher",
    "com.google.android.leanbacklauncher",
    "com.google.android.tvrecommendations",
    "com.google.android.leanbacklauncher.recommendations",
    "com.google.android.videos",
    "com.tcl.tvplus",
    "com.tcl.channel",
    "com.tcl.tv.tclhome_passive",
    "com.tcl.waterfall.overseas",
    "com.tcl.partnercustomizer",
    "com.tcl.appcenter",
    "com.tcl.appmarket2"
)

foreach ($pkg in $packagesToRestore) {
    Write-Host "Reactivando $pkg..." -ForegroundColor Gray
    & $adb -s $target shell pm enable $pkg 2>$null
}

Write-Host "Restaurando launcher original del televisor..." -ForegroundColor Green
$installed = (& $adb -s $target shell pm list packages) -replace "^package:", "" | ForEach-Object { $_.Trim() }
if ($installed -contains "com.google.android.apps.tv.launcherx") {
    & $adb -s $target shell cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity 2>$null
} elseif ($installed -contains "com.google.android.tvlauncher") {
    & $adb -s $target shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity 2>$null
}
& $adb -s $target shell input keyevent KEYCODE_HOME

Write-Host "`nGoogle TV restaurado correctamente." -ForegroundColor Cyan
