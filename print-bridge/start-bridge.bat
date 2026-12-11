@echo off
title RestPOS - Puente de impresion
cd /d "%~dp0"
echo Iniciando el puente de impresion de RestPOS...
echo (Dejá esta ventana abierta mientras uses RestPOS en esta PC)
echo.
node server.js
echo.
echo El puente se detuvo. Si no era intencional, revisá el mensaje de arriba.
pause
