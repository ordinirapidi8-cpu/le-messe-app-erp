/**
 * Servidor combinado de RestPOS para PC/Windows (modo kiosco).
 *
 * Por qué existe: las pantallas touch que corren Windows (no Android) no pueden
 * instalar la app nativa (apps/android es un .apk, solo corre en Android). Para que
 * esas PCs se vean y se comporten igual que la app nativa (Regla 1), se usa el mismo
 * sitio web (docs/index.html) pero servido localmente y abierto en modo kiosco
 * (pantalla completa, sin barra de navegador, sin forma de salir sin querer) — ver
 * iniciar.bat en esta misma carpeta.
 *
 * Este script hace DOS cosas en un solo proceso (antes eran dos pasos separados:
 * abrir print-bridge/start-bridge.bat y además abrir el sitio público en el navegador):
 *
 *   1. Sirve docs/ como sitio estático en http://127.0.0.1:9123/ — así la PC no
 *      depende de internet ni del sitio público de GitHub Pages para funcionar.
 *   2. Expone el mismo puente de impresión que print-bridge/server.js (GET /ping,
 *      POST /print) para las impresoras térmicas — ver ese archivo para el detalle
 *      de por qué hace falta y cómo arma los bytes ESC/POS.
 *
 * Al estar todo en el MISMO origen (http://127.0.0.1:9123), el navegador ya no
 * necesita CORS para hablar con el puente de impresión (antes el sitio venía de
 * GitHub Pages, un origen distinto al del puente) — pero se dejan las cabeceras
 * CORS de todas formas, por si alguien abre el sitio desde otro origen para probar.
 *
 * Escucha SOLO en 127.0.0.1 (no es accesible desde otra PC ni pide permiso especial
 * al Firewall de Windows, porque el tráfico de loopback no lo filtra la red).
 *
 * Sin dependencias de npm — solo módulos propios de Node (fs, path, http, net).
 */
const http = require("http");
const net = require("net");
const fs = require("fs");
const path = require("path");

const PORT = 9123;
const DOCS_DIR = path.join(__dirname, "..", "docs");

// ---------------------------------------------------------------------------
// Parte 1: servidor estático para docs/
// ---------------------------------------------------------------------------
const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".mjs": "application/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".svg": "image/svg+xml",
  ".ico": "image/x-icon",
  ".webmanifest": "application/manifest+json; charset=utf-8",
};

function serveStatic(req, res, urlPath) {
  // Quita query string y decodifica %20 etc.
  let cleanPath = decodeURIComponent(urlPath.split("?")[0]);
  if (cleanPath === "/") cleanPath = "/index.html";

  // Evita salir de DOCS_DIR con "..": resuelve y confirma que sigue adentro.
  // (el + path.sep es a propósito: sin él, una carpeta vecina tipo "docs-evil"
  // pasaría el chequeo solo por empezar con las mismas letras que "docs").
  const resolved = path.normalize(path.join(DOCS_DIR, cleanPath));
  if (resolved !== DOCS_DIR && !resolved.startsWith(DOCS_DIR + path.sep)) {
    res.writeHead(403);
    res.end("Prohibido");
    return;
  }

  fs.readFile(resolved, (err, data) => {
    if (err) {
      res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" });
      res.end("No encontrado: " + cleanPath);
      return;
    }
    const ext = path.extname(resolved).toLowerCase();
    res.writeHead(200, {
      "Content-Type": MIME_TYPES[ext] || "application/octet-stream",
      // Sin caché: que un "git pull" + reiniciar el server siempre se vea al toque,
      // sin que el navegador se quede sirviendo una versión vieja desde su caché.
      "Cache-Control": "no-cache, no-store, must-revalidate",
    });
    res.end(data);
  });
}

// ---------------------------------------------------------------------------
// Parte 2: puente de impresión (idéntico a print-bridge/server.js)
// ---------------------------------------------------------------------------
const INIT = Buffer.from([0x1b, 0x40]); // ESC @ — reinicia la impresora
const CANCEL_KANJI = Buffer.from([0x1c, 0x2e]); // FS . — desactiva modo caracteres chinos
const SELECT_CODEPAGE = Buffer.from([0x1b, 0x74, 16]); // ESC t 16 — tabla WPC1252
const ALIGN_LEFT = Buffer.from([0x1b, 0x61, 0x00]); // ESC a 0
const CUT = Buffer.from([0x1d, 0x56, 0x42, 0x00]); // GS V 66 0 — corte parcial

const CP1252_HIGH = {
  0x20ac: 0x80, 0x201a: 0x82, 0x0192: 0x83, 0x201e: 0x84, 0x2026: 0x85,
  0x2020: 0x86, 0x2021: 0x87, 0x02c6: 0x88, 0x2030: 0x89, 0x0160: 0x8a,
  0x2039: 0x8b, 0x0152: 0x8c, 0x017d: 0x8e, 0x2018: 0x91, 0x2019: 0x92,
  0x201c: 0x93, 0x201d: 0x94, 0x2022: 0x95, 0x2013: 0x96, 0x2014: 0x97,
  0x02dc: 0x98, 0x2122: 0x99, 0x0161: 0x9a, 0x203a: 0x9b, 0x0153: 0x9c,
  0x017e: 0x9e, 0x0178: 0x9f,
};
function cp1252Encode(str) {
  const out = Buffer.alloc(str.length);
  for (let i = 0; i < str.length; i++) {
    const code = str.charCodeAt(i);
    if (code < 0x80 || (code >= 0xa0 && code <= 0xff)) {
      out[i] = code;
    } else if (CP1252_HIGH[code] !== undefined) {
      out[i] = CP1252_HIGH[code];
    } else {
      out[i] = 0x3f;
    }
  }
  return out;
}

function buildEscPos(text, cut) {
  const body = cp1252Encode(text.replace(/ /g, " ").replace(/\n+$/g, "") + "\n\n\n");
  const parts = [INIT, CANCEL_KANJI, ALIGN_LEFT, SELECT_CODEPAGE, body];
  if (cut) parts.push(CUT);
  return Buffer.concat(parts);
}

function printRaw(ip, port, bytes) {
  return new Promise((resolve, reject) => {
    const socket = new net.Socket();
    let done = false;
    const finish = (err) => {
      if (done) return;
      done = true;
      socket.destroy();
      if (err) reject(err);
      else resolve();
    };
    socket.setTimeout(4000, () => finish(new Error("Tiempo de espera agotado conectando con la impresora")));
    socket.once("error", (err) => finish(err));
    socket.connect(port, ip, () => {
      socket.write(bytes, (err) => {
        if (err) return finish(err);
        setTimeout(() => finish(), 150);
      });
    });
  });
}

function setCors(res, origin) {
  res.setHeader("Access-Control-Allow-Origin", origin || "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
}

function sendJson(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(body);
}

// ---------------------------------------------------------------------------
// Servidor único: reparte entre /ping, /print y estático según la ruta.
// ---------------------------------------------------------------------------
const server = http.createServer((req, res) => {
  setCors(res, req.headers.origin);

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }

  if (req.method === "GET" && req.url === "/ping") {
    sendJson(res, 200, { ok: true, name: "RestPOS Print Bridge", version: "1.0" });
    return;
  }

  if (req.method === "POST" && req.url === "/print") {
    let raw = "";
    req.on("data", (chunk) => {
      raw += chunk;
      if (raw.length > 2_000_000) req.destroy();
    });
    req.on("end", async () => {
      let data;
      try {
        data = JSON.parse(raw || "{}");
      } catch (e) {
        sendJson(res, 400, { ok: false, error: "JSON inválido" });
        return;
      }
      const { ip, text } = data;
      const port = Number(data.port) || 9100;
      const cut = data.cut !== false;
      if (!ip || typeof ip !== "string") {
        sendJson(res, 400, { ok: false, error: "Falta la IP de la impresora" });
        return;
      }
      if (!text || typeof text !== "string") {
        sendJson(res, 400, { ok: false, error: "Falta el texto de la comanda" });
        return;
      }
      try {
        const bytes = buildEscPos(text, cut);
        await printRaw(ip, port, bytes);
        console.log(`[RestPOS] Impreso OK -> ${ip}:${port}`);
        sendJson(res, 200, { ok: true });
      } catch (err) {
        console.error(`[RestPOS] Falló imprimiendo en ${ip}:${port} ->`, err.message);
        sendJson(res, 500, { ok: false, error: err.message || String(err) });
      }
    });
    return;
  }

  if (req.method === "GET") {
    serveStatic(req, res, req.url);
    return;
  }

  sendJson(res, 404, { ok: false, error: "No encontrado" });
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`RestPOS escuchando en http://127.0.0.1:${PORT}`);
  console.log(`Sirviendo sitio desde: ${DOCS_DIR}`);
  console.log("Dejá esta ventana abierta mientras uses RestPOS en esta PC. Para salir, cerrá la ventana o Ctrl+C.");
});
