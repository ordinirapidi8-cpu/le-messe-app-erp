@echo off
REM Doble clic para instalar/actualizar el APK en todas las tablets conectadas.
REM Doble clic no sirve para pasar argumentos: para compilar de nuevo antes de instalar,
REM abre una terminal en esta carpeta y corre:  install-all.bat -Build
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-all.ps1" %*
pause
