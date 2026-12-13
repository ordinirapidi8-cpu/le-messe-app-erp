# Crea un acceso directo en la carpeta de Inicio de Windows para que RestPOS
# arranque solo (minimizado) cada vez que se prenda esta PC. Se puede volver
# a correr sin problema: simplemente reemplaza el acceso directo anterior.

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$target = Join-Path $scriptDir "iniciar.bat"
$startupDir = [Environment]::GetFolderPath("Startup")
$shortcutPath = Join-Path $startupDir "RestPOS.lnk"

Write-Host "Esto va a configurar RestPOS para que arranque solo, en pantalla"
Write-Host "completa, cada vez que se prenda esta PC."
Write-Host ""
Read-Host "Presiona Enter para continuar"

$shell = New-Object -ComObject WScript.Shell
$shortcut = $shell.CreateShortcut($shortcutPath)
$shortcut.TargetPath = $target
$shortcut.WorkingDirectory = $scriptDir
$shortcut.WindowStyle = 7  # 7 = ventana minimizada al arrancar
$shortcut.Description = "RestPOS - arranque automatico en modo kiosco"
$shortcut.Save()

if (Test-Path $shortcutPath) {
    Write-Host ""
    Write-Host "Listo. RestPOS va a arrancar solo la proxima vez que se prenda esta PC."
    Write-Host "Para probarlo ahora mismo sin reiniciar, cerra esta ventana y hacele"
    Write-Host "doble clic a iniciar.bat (en esta misma carpeta)."
} else {
    Write-Host ""
    Write-Host "Algo fallo creando el acceso directo. Lo podes hacer a mano:"
    Write-Host "  1. Win+R, escribi shell:startup y Enter"
    Write-Host "  2. Copia iniciar.bat ahi adentro (o crea un acceso directo a el)"
}
Write-Host ""
Read-Host "Presiona Enter para cerrar"
