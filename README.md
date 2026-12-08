# Restaurant ERP

Sistema de gestión para restaurantes: POS para tablet Android (mesas, cocina, caja),
panel web de administración, e inventario — con una base de datos Firestore independiente
por cada restaurante cliente (ver `firebase/README.md`).

## Estructura

```
apps/
  android/      App POS para tablet (mesas, pedidos, cocina, caja)
  web-admin/    Panel web administrativo (ventas, inventario, reportes)
firebase/        Aprovisionamiento multi-tenant: reglas, índices, seed y el script
                  new-restaurant.sh que crea un proyecto Firebase nuevo por cliente
demo/            Demo interactiva en HTML/CSS/JS (sin dependencias) para mostrar
                  el flujo completo del producto sin necesidad de backend
docs/            Notas de diagnóstico, decisiones de arquitectura, etc.
```

## Estado actual

- [x] Demo interactiva navegable (Mesas, Cocina, Caja, Inventario, Admin)
- [x] Esquema de aprovisionamiento Firebase por tenant (reglas, seed, script)
- [x] App Android (POS de tablet) — Mesas, Cocina y Caja; código fuente listo,
      falta compilar/probar en Android Studio (ver `apps/android/README.md`)
- [ ] Panel web Admin
- [ ] Integración con impresora (Print Bridge)

## Desarrollo local

El proyecto de Firebase incluye el emulador de Firestore/Auth/Hosting para desarrollar
sin tocar ningún proyecto real ni gastar cuota — ver `firebase/README.md`.
