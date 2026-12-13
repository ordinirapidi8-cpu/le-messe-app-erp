# Puente de impresión local (RestPOS para PC/Windows)

> **Si estás armando una PC/pantalla touch con Windows desde cero**, usá
> `windows-kiosk/` en vez de esta carpeta: trae esto mismo ya integrado, más el sitio
> servido localmente y abierto en modo kiosco (pantalla completa). Esta carpeta
> (`print-bridge/`) queda tal cual para quien ya la tenga instalada así.

## Por qué hace falta esto

Dentro de la app Android nativa, cuando se toca "Hacer pedido" la comanda se manda sola a la
impresora de Cocina/Bar por red o Bluetooth — no hay que tocar nada más.

En una PC con el sitio abierto en el navegador (Chrome/Edge, instalado como app o no), eso no
es posible directamente: un navegador no tiene forma de abrir una conexión de red cruda contra
una impresora térmica (es una restricción de seguridad de los navegadores, no un límite de
RestPOS). Por eso hace falta este "puente": un programita chiquito que corre en la misma PC,
que sí puede hablar con la impresora, y al que la página web le pide "imprimí esto" por una
conexión local (`http://127.0.0.1:9123`, nunca sale a internet ni es accesible desde otra PC).

Con el puente corriendo, tocar **"Hacer pedido"** manda la comanda derecho a la impresora de
Cocina y/o Bar (según la categoría de cada producto), sin botones extra — igual que en Android.
Si el puente no está corriendo, todo sigue funcionando como antes: aparecen los botones
manuales de "Guardar/Imprimir PDF" e "Imprimir en tickera" para imprimir a mano.

## Requisitos

- Que la impresora esté en la misma red (Wi-Fi/cable) que esta PC, y configurada en
  RestPOS → Config → Impresoras con su **IP** y la conexión puesta en **"🌐 Red/IP"**.
- **Node.js** instalado en esta PC (una sola vez). Si no lo tenés: https://nodejs.org (instalá
  la versión "LTS"). No hace falta nada más — este puente no usa ninguna librería externa.

## Cómo usarlo

1. Doble clic en **`start-bridge.bat`** (en esta misma carpeta).
2. Se abre una ventanita negra que dice *"RestPOS Print Bridge escuchando en
   http://127.0.0.1:9123"* — dejala abierta mientras uses RestPOS en esta PC (se puede
   minimizar).
3. Abrí/recargá RestPOS en el navegador. En **Config → Impresoras**, al lado de cada impresora
   con IP configurada, debería decir **"🟢 Puente local (PC) activo"**.
4. Listo: al tocar "Hacer pedido" en Mesas, la comanda sale sola por esa impresora.

## Para que arranque solo con Windows (opcional pero recomendado)

Así no hay que acordarse de abrirlo cada vez:

1. Presioná `Win + R`, escribí `shell:startup` y Enter (abre la carpeta de inicio de Windows).
2. Hacé clic derecho sobre `start-bridge.bat` → **Crear acceso directo**.
3. Arrastrá ese acceso directo a la carpeta que se abrió en el paso 1.

Desde el próximo reinicio de la PC, el puente arranca solo (minimizado o no, según Windows) y
queda listo antes de que abras RestPOS.

## Si algo no imprime

- ¿La ventanita del puente está abierta? Si se cerró, volvé a abrir `start-bridge.bat`.
- ¿La impresora está encendida y en la misma red? Probá hacer ping a su IP desde esta PC
  (`ping 192.168.1.50`, por ejemplo) para confirmar que se ve.
- ¿El puerto configurado es el correcto? La mayoría de las impresoras térmicas de red usan el
  **9100** (ya es el valor que trae por defecto RestPOS si no se cambia nada).
- Revisá la ventanita del puente: ahí aparece el motivo exacto si algo falla (por ejemplo
  "ECONNREFUSED" = la impresora no contesta en esa IP/puerto; "ETIMEDOUT" = no se pudo
  conectar, revisá la red).
- Como respaldo, siempre queda disponible el botón manual "🖨️ Guardar / Imprimir PDF" junto a
  cada comanda.
