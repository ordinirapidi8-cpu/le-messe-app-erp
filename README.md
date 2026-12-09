# Restaurant ERP

Sistema de gestión para restaurantes: Mesas, Pedidos/Cocina, Caja (POS), Ventas,
Insumos/Compras y Reportes — todo en **una sola página web** (`docs/index.html`),
pensado para operarse 100% desde el navegador de un teléfono/tablet (sin PC, sin
Android Studio). Cada restaurante cliente tiene su propio proyecto de Firebase
aislado y su propio repositorio/sitio de GitHub Pages — ver `firebase/README.md`
para el proceso de instalación de un cliente nuevo.

## Estructura

```
docs/            La app real, en producción: docs/index.html (Mesas, Pedidos/Cocina,
                  Caja, Configuración: Empresa, Impresoras, PIN, Ventas, Insumos y
                  compras, Reportes). Se sirve tal cual vía GitHub Pages.
firebase/        Reglas de seguridad (firestore.rules) e instrucciones de
                  aprovisionamiento multi-tenant — ver firebase/README.md para el
                  paso a paso (manual, desde el navegador) de instalar un cliente nuevo.
apps/android/    App POS nativa para tablet — EN PAUSA (hasta ampliar RAM del equipo
                  de desarrollo). No es necesaria para operar: docs/index.html ya
                  cubre todo el flujo desde el navegador.
apps/web-admin/  Carpeta reservada de un diseño anterior — sin uso actualmente,
                  el panel admin vive dentro de docs/index.html (pestaña Configuración).
demo/            Prototipo HTML/CSS/JS de una etapa anterior del proyecto — sin uso
                  actualmente, superado por docs/index.html.
```

## Estado actual

- [x] App web completa y en producción (`docs/index.html`): Mesas, Pedidos/Cocina,
      Caja (con factura imprimible por PDF y por tickera física vía RawBT), Ventas,
      Insumos y compras, Reportes (Corte Z), y Configuración (Empresa, Impresoras, PIN)
- [x] Impresión de comandas/factura/reportes por tickera física (red o Bluetooth) vía
      app puente (RawBT) + Web Share API — sin bridge no es posible desde un navegador
- [x] Aprovisionamiento multi-tenant: reglas de Firestore + instalación manual desde
      el navegador (ver `firebase/README.md`) — cada cliente, proyecto y sitio aparte
- [ ] App Android nativa (POS de tablet) — código fuente en `apps/android/`, EN PAUSA

## Desarrollo local

El proyecto de Firebase incluye el emulador de Firestore/Auth/Hosting para desarrollar
sin tocar ningún proyecto real ni gastar cuota — ver `firebase/README.md`.
