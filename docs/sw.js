// Service worker mínimo: solo existe para que el navegador permita
// "Instalar app" / "Agregar a pantalla de inicio" en modo pantalla completa.
// La app necesita internet para hablar con Firebase, así que no se
// cachean datos; cada petición va directo a la red.
self.addEventListener("install", (event) => {
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  event.waitUntil(self.clients.claim());
});

self.addEventListener("fetch", (event) => {
  event.respondWith(fetch(event.request));
});
