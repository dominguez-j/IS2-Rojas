#!/usr/bin/env node
/**
 * Proxy SOLO para desarrollo web local.
 *
 * El gateway desplegado rechaza el preflight CORS desde http://localhost
 * (403), así que el navegador no puede loguear. Este proxy escucha en
 * localhost, reenvía cada request al gateway SIN el header `Origin` (como
 * curl) y agrega los headers CORS a la respuesta.
 *
 * Los pedidos HTTP se reenvían con `fetch`, pero un upgrade a WebSocket
 * (`/api/v1/ws`) no puede manejarse así: se puentea el handshake hacia el
 * gateway y se conectan los dos sockets en ambos sentidos.
 *
 * Uso:
 *   npm run dev:proxy                      # terminal 1
 *   npm run web:proxy                      # terminal 2
 *
 * Variables opcionales:
 *   PROXY_TARGET  URL del gateway (default: EXPO_PUBLIC_API_URL de
 *                 apps/client/.env)
 *   PROXY_PORT    puerto local (default: 8787)
 *
 * No se usa en producción ni en mobile (native no aplica CORS).
 */
import {Buffer} from 'node:buffer';
import {existsSync, readFileSync} from 'node:fs';
import {createServer, request as httpRequest} from 'node:http';
import {request as httpsRequest} from 'node:https';
import {dirname, join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {parseEnv} from 'node:util';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

function defaultTarget() {
  const envPath = join(root, 'apps/client/.env');
  const gatewayUrl = existsSync(envPath)
    ? parseEnv(readFileSync(envPath, 'utf8')).EXPO_PUBLIC_API_URL?.trim()
    : undefined;
  if (!gatewayUrl) {
    throw new Error(
      'Configurá PROXY_TARGET o EXPO_PUBLIC_API_URL en apps/client/.env.',
    );
  }
  return gatewayUrl;
}

const target = (process.env.PROXY_TARGET ?? defaultTarget()).replace(/\/$/, '');
const port = Number(process.env.PROXY_PORT ?? 8787);
const targetUrl = new URL(target);
const targetBasePath = targetUrl.pathname.replace(/\/$/, '');
const requestUpstream =
  targetUrl.protocol === 'https:' ? httpsRequest : httpRequest;

const HOP_BY_HOP = new Set([
  'connection',
  'keep-alive',
  'transfer-encoding',
  'upgrade',
  'host',
  'origin',
  'referer',
  'content-length',
]);

function corsHeaders(req) {
  return {
    'Access-Control-Allow-Origin': req.headers.origin ?? '*',
    'Access-Control-Allow-Methods': 'GET, POST, PUT, PATCH, DELETE, OPTIONS',
    'Access-Control-Allow-Headers':
      req.headers['access-control-request-headers'] ??
      'Authorization, Content-Type',
    'Access-Control-Expose-Headers': 'X-RateLimit-Remaining, ETag',
    // Permite que el navegador guarde/envíe la cookie HttpOnly de sesión.
    'Access-Control-Allow-Credentials': 'true',
    'Access-Control-Max-Age': '600',
    Vary: 'Origin',
  };
}

async function readBody(req) {
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  return chunks.length ? Buffer.concat(chunks) : undefined;
}

/** Serializa el encabezado de una respuesta upstream para escribirla en un socket crudo. */
function formatResponseHead(response) {
  const lines = [`HTTP/1.1 ${response.statusCode} ${response.statusMessage}`];
  for (let i = 0; i < response.rawHeaders.length; i += 2) {
    lines.push(`${response.rawHeaders[i]}: ${response.rawHeaders[i + 1]}`);
  }
  return `${lines.join('\r\n')}\r\n\r\n`;
}

const server = createServer(async (req, res) => {
  if (req.method === 'OPTIONS') {
    res.writeHead(204, corsHeaders(req));
    res.end();
    return;
  }

  const headers = {};
  for (const [name, value] of Object.entries(req.headers)) {
    if (!HOP_BY_HOP.has(name) && value !== undefined) {
      headers[name] = Array.isArray(value) ? value.join(', ') : value;
    }
  }

  try {
    const body = await readBody(req);
    const upstream = await fetch(`${target}${req.url}`, {
      method: req.method,
      headers,
      body,
    });

    const responseHeaders = corsHeaders(req);
    upstream.headers.forEach((value, name) => {
      if (!HOP_BY_HOP.has(name) && name !== 'content-encoding') {
        responseHeaders[name] = value;
      }
    });

    const payload = Buffer.from(await upstream.arrayBuffer());
    res.writeHead(upstream.status, responseHeaders);
    res.end(payload);
    console.log(`${req.method} ${req.url} → ${upstream.status}`);
  } catch (error) {
    res.writeHead(502, {
      ...corsHeaders(req),
      'Content-Type': 'application/json',
    });
    res.end(JSON.stringify({error: 'dev_proxy_upstream_error'}));
    console.error(`${req.method} ${req.url} → error:`, error.message);
  }
});

// Un pedido de upgrade (WebSocket) no pasa por el handler HTTP: `fetch` no puede
// túnelerlo. Se repite el handshake contra el gateway y, si responde 101, se
// conectan los dos sockets; cualquier otra respuesta se devuelve tal cual.
server.on('upgrade', (req, socket, head) => {
  // Igual que en los pedidos HTTP, `Origin` se descarta: el gateway responde
  // 403 a un handshake con un origen no listado (el navegador manda
  // http://localhost:8081). La auth del WS viaja en el token de la query.
  const headers = {...req.headers, host: targetUrl.host};
  delete headers.origin;
  delete headers.referer;

  const upstream = requestUpstream({
    hostname: targetUrl.hostname,
    port: targetUrl.port || (targetUrl.protocol === 'https:' ? 443 : 80),
    path: `${targetBasePath}${req.url}`,
    method: req.method,
    headers,
  });

  upstream.on('upgrade', (response, upstreamSocket, upstreamHead) => {
    socket.write(formatResponseHead(response));
    if (upstreamHead.length) socket.write(upstreamHead);
    if (head.length) upstreamSocket.write(head);
    upstreamSocket.pipe(socket);
    socket.pipe(upstreamSocket);
    upstreamSocket.on('error', () => socket.destroy());
    socket.on('error', () => upstreamSocket.destroy());
    console.log(`WS ${req.url} → ${response.statusCode}`);
  });

  upstream.on('response', response => {
    // El gateway rechazó el upgrade (por ejemplo 401 sin token): se devuelve la
    // respuesta HTTP completa y `pipe` cierra el socket cuando termina el body.
    socket.write(formatResponseHead(response));
    response.pipe(socket);
    console.log(`WS ${req.url} → ${response.statusCode} (sin upgrade)`);
  });

  upstream.on('error', error => {
    console.error(`WS ${req.url} → error:`, error.message);
    socket.destroy();
  });

  socket.on('error', () => upstream.destroy());
  upstream.end();
});

server.listen(port, () => {
  console.log(`Proxy CORS de desarrollo: http://localhost:${port} → ${target}`);
});
