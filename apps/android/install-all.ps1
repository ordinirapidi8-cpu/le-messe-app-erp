# Instala (o actualiza) el APK de producción en TODAS las tablets conectadas a la vez,
# en vez de pasar el archivo tablet por tablet (USB/Drive) como en la Parte 1 de la guía.
#
# Requisito, UNA SOLA VEZ por tablet: activar Opciones de desarrollador + Depuración USB
#   Ajustes -> Acerca de la tablet -> tocar "Número de compilación" 7 veces
#   Ajustes -> Sistema -> Opciones de desarrollador -> activar "Depuración USB"
# Al conectar el cable por primera vez, la tablet muestra un diálogo "¿Permitir depuración
# USB?" con la huella de esta PC — acéptalo y marca "Permitir siempre desde esta
# computadora" para no verlo de nuevo.
#
# Después de eso, instalar o actualizar YA NO necesita cable ni USB cada vez: con
# "Depuración inalámbrica" (Android 11+, en el mismo menú de Opciones de desarrollador)
# puedes emparejar una vez por Wi-Fi y de ahí en adelante este script encuentra la tablet
# sola en la red. Ver la sección de la guía sobre esto para los comandos de emparejado.
#
# Uso:
#   .\install-all.ps1          # instala el APK ya compilado
#   .\install-all.ps1 -Build   # compila de nuevo (gradlew assembleProdRelease) y luego instala

param(
    [switch]$Build
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

if ($Build) {
    Write-Host "Compilando ./gradlew assembleProdRelease ..." -ForegroundColor Cyan
    & .\gradlew.bat assembleProdRelease
    if ($LASTEXITCODE -ne 0) {
        Write-Host "La compilación falló — revisa el error de arriba." -ForegroundColor Red
        exit 1
    }
}

$apk = Join-Path $root "app\build\outputs\apk\prod\release\app-prod-release.apk"
if (-not (Test-Path $apk)) {
    Write-Host "No se encontró el APK en $apk" -ForegroundColor Red
    Write-Host "Corre '.\install-all.ps1 -Build' o compílalo primero con ./gradlew assembleProdRelease" -ForegroundColor Red
    exit 1
}

# Busca adb: primero en el PATH, luego en la ubicación típica del SDK de Android Studio.
$adbCmd = Get-Command adb -ErrorAction SilentlyContinue
if ($adbCmd) {
    $adb = $adbCmd.Source
} else {
    $candidate = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $candidate) {
        $adb = $candidate
    } else {
        $adb = $null
    }
}
if (-not $adb) {
    Write-Host "No se encontró adb." -ForegroundColor Red
    Write-Host "Instálalo desde Android Studio: Tools -> SDK Manager -> pestaña SDK Tools -> 'Android SDK Platform-Tools'." -ForegroundColor Red
    exit 1
}

Write-Host "Usando adb en: $adb" -ForegroundColor DarkGray

$devicesOutput = & $adb devices
$deviceIds = @()
foreach ($line in $devicesOutput) {
    if ($line -match "^(\S+)\s+device$") {
        $deviceIds += $Matches[1]
    }
}

if ($deviceIds.Count -eq 0) {
    Write-Host "No hay tablets conectadas y autorizadas." -ForegroundColor Yellow
    Write-Host "Conecta por USB (o por Wi-Fi con 'adb connect <ip>:<puerto>') y acepta el diálogo de depuración en la tablet." -ForegroundColor Yellow
    exit 1
}

Write-Host "Tablets detectadas: $($deviceIds.Count)" -ForegroundColor Cyan
$fallos = @()
foreach ($id in $deviceIds) {
    Write-Host "Instalando en $id ..." -ForegroundColor Cyan
    & $adb -s $id install -r $apk
    if ($LASTEXITCODE -ne 0) {
        $fallos += $id
    }
}

if ($fallos.Count -gt 0) {
    Write-Host "Fallaron: $($fallos -join ', ')" -ForegroundColor Red
    exit 1
}
Write-Host "Listo: instalado/actualizado en $($deviceIds.Count) tablet(s)." -ForegroundColor Green
