/**
 * Puente de impresión local para RestPOS (versión web/escritorio).
 *
 * Por qué existe: un navegador (Chrome/Edge, incluso el sitio "instalado como app")
 * no puede abrir un socket TCP crudo contra una impresora de red — esa capacidad no
 * existe en la Web API por razones de seguridad. En el celular/tablet con la app
 * Android nativa esto no hace falta (Android sí puede abrir el socket directo, ver
 * apps/android/.../print/ComandaPrinter.kt), pero en una PC Windows corriendo el
 * sitio en el navegador, hace falta "algo" corriendo en esa misma PC que sí pueda
 * hablar con la impresora por la red local y a quien el navegador le pueda pedir
 * "imprimí esto" por una conexión local (http://127.0.0.1).
 *
 * Este script es exactamente eso: un servidor HTTP mínimo, sin dependencias de
 * npm (solo módulos propios de Node), que:
 *   - Escucha SOLO en 127.0.0.1 (localhost) — no es accesible desde otra PC.
 *   - Expone GET /ping, para que la página web pueda saber si el puente está activo.
 *   - Expone POST /print, que recibe {ip, port, text, cut} y abre un socket TCP
 *     directo a esa impresora (puerto 9100 = el estándar "RAW/JetDirect" de casi
 *     toda impresora térmica ESC/POS con placa de red), le manda los bytes armados
 *     en build(), y cierra la conexión.
 *
 * La construcción de los bytes (init + tabla de códigos + corte de papel) es la
 * misma lógica que apps/android/.../print/EscPos.kt, para que una comanda se vea
 * igual salga por donde salga, codificada en windows-1252 (que cubre tildes/ñ/¿/¡
 * y además el guion largo "—" que usa buildComandaText — ese guion NO es parte de
 * Latin-1/ISO-8859-1, así que Buffer.from(str, "latin1") lo rompe; hace falta una
 * tabla propia de windows-1252 para los puntos de código 0x80-0x9F).
 */
const http = require("http");
const net = require("net");

const PORT = 9123;

const INIT = Buffer.from([0x1b, 0x40]); // ESC @ — reinicia la impresora
// FS . — Cancel Kanji Character Mode. Muchos clones ESC/POS genéricos traen de fábrica un
// modo de caracteres chinos (GBK) activado, que agrupa de a DOS bytes cualquier byte ≥ 0x80
// (todas las tildes/ñ en windows-1252) junto con el byte siguiente y los imprime como un
// símbolo chino — por eso SELECT_CODEPAGE solo no bastaba en algunos equipos (ver el mismo
// comentario, con más detalle, en apps/android/.../print/EscPos.kt).
const CANCEL_KANJI = Buffer.from([0x1c, 0x2e]);
const SELECT_CODEPAGE = Buffer.from([0x1b, 0x74, 16]); // ESC t 16 — tabla WPC1252
const ALIGN_LEFT = Buffer.from([0x1b, 0x61, 0x00]); // ESC a 0
const CUT = Buffer.from([0x1d, 0x56, 0x42, 0x00]); // GS V 66 0 — corte parcial con feed 0

// Puntos de código Unicode 0x80-0x9F que windows-1252 define distinto de ISO-8859-1/Latin-1
// (ahí es donde viven el guion largo/corto, comillas tipográficas, viñeta, etc).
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
      out[i] = code; // Latin-1 y windows-1252 coinciden en estos rangos
    } else if (CP1252_HIGH[code] !== undefined) {
      out[i] = CP1252_HIGH[code];
    } else {
      out[i] = 0x3f; // "?" — carácter sin equivalente en esta tabla
    }
  }
  return out;
}

function buildEscPos(text, cut) {
  // NBSP (U+00A0) normalizado a espacio normal: algunos formatos de hora del navegador en
  // español usan NBSP como separador ("04:26 p. m.") — un espacio normal es seguro en
  // cualquier tabla de un solo byte, NBSP no lo es garantizado en todo modelo de impresora.
  const body = cp1252Encode(text.replace(/ /g, " ").replace(/\n+$/g, "") + "\n\n\n");
  const parts = [INIT, CANCEL_KANJI, ALIGN_LEFT, SELECT_CODEPAGE, body];
  if (cut) parts.push(CUT);
  return Buffer.concat(parts);
}

/** Abre un socket TCP a ip:port, manda los bytes, y cierra. Con timeout propio. */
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
        // Pequeña pausa para dejar que el buffer salga antes de cerrar el socket.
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
      if (raw.length > 2_000_000) req.destroy(); // tope de seguridad, una comanda nunca pesa esto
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
        console.log(`[print-bridge] Impreso OK -> ${ip}:${port}`);
        sendJson(res, 200, { ok: true });
      } catch (err) {
        console.error(`[print-bridge] Falló imprimiendo en ${ip}:${port} ->`, err.message);
        sendJson(res, 500, { ok: false, error: err.message || String(err) });
      }
    });
    return;
  }

  sendJson(res, 404, { ok: false, error: "No encontrado" });
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`RestPOS Print Bridge escuchando en http://127.0.0.1:${PORT}`);
  console.log("Dejá esta ventana abierta mientras uses RestPOS en esta PC. Para salir, cerrá la ventana o Ctrl+C.");
});
