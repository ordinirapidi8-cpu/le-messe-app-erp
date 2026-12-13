@echo off
title RestPOS - Kiosco
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 (
    echo No se encontro Node.js instalado en esta PC.
    echo Instalalo desde https://nodejs.org ^(version LTS^) y volve a abrir este archivo.
    echo.
    pause
    exit /b 1
)

echo Iniciando RestPOS...
start "RestPOS Server" /min cmd /c node server.js

echo Esperando a que el servidor arranque...
set intentos=0
:waitserver
curl -s -o nul -w "%%{http_code}" http://127.0.0.1:9123/ping 2>nul | find "200" >nul
if not errorlevel 1 goto serverready
set /a intentos+=1
if %intentos% GEQ 20 (
    echo El servidor tardo mas de lo esperado. Revisa la ventana "RestPOS Server"
    echo ^(deberia decir "RestPOS escuchando en http://127.0.0.1:9123"^).
    goto watchloop
)
timeout /t 1 /nobreak >nul
goto waitserver

:serverready
echo Servidor listo.

:watchloop
tasklist /FI "IMAGENAME eq msedge.exe" 2>NUL | find /I "msedge.exe" >NUL
if errorlevel 1 (
    start "" msedge --kiosk "http://127.0.0.1:9123" --edge-kiosk-type=fullscreen --no-first-run --no-default-browser-check
)
timeout /t 5 /nobreak >nul
goto watchloop
