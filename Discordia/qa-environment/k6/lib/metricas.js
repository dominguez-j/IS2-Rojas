// Métricas propias de las pruebas: latencia por endpoint y por mensaje de chat, y el reporte final
// ordenado de lo más lento a lo más rápido.
import {Counter, Rate, Trend} from 'k6/metrics';

// Un Trend por endpoint (k6 solo permite crearlos al cargar el script). La clave identifica el
// endpoint sin los ids, para agrupar todas las llamadas al mismo.
export const ENDPOINTS = {
  servidores: 'GET /servers/',
  servidor: 'GET /servers/{id}',
  canales: 'GET /servers/{id}/channels',
  canales_agrupados: 'GET /servers/{id}/channels/grouped',
  miembros: 'GET /servers/{id}/members',
  roles: 'GET /servers/{id}/roles',
  mensajes: 'GET /channels/{id}/messages',
  lecturas: 'GET /channels/read-states?serverId=',
  conversaciones: 'GET /conversations',
  login: 'POST /auth/login',
};

const trends = Object.fromEntries(
  Object.keys(ENDPOINTS).map(key => [key, new Trend(`lat_${key}`, true)]),
);
const errores = new Rate('errores_http');
const limitados = new Counter('rechazos_429');

// Mensajes de chat: hasta el `ack` del que lo manda y hasta que le llega a otro miembro del canal.
export const mensajeAck = new Trend('mensaje_ack', true);
export const mensajeEntrega = new Trend('mensaje_entrega', true);
export const mensajeErrores = new Rate('mensaje_errores');
export const wsConexion = new Trend('ws_conexion_ready', true);

export function track(key, response) {
  trends[key].add(response.timings.duration);
  errores.add(response.status >= 400, {endpoint: key});
  if (response.status === 429) limitados.add(1);
  return response;
}

const fmt = ms => (ms === undefined ? '-' : ms >= 1000 ? `${(ms / 1000).toFixed(2)} s` : `${Math.round(ms)} ms`);

function fila(nombre, values) {
  return [nombre.padEnd(40), fmt(values.med).padStart(9), fmt(values['p(95)']).padStart(9),
    fmt(values['p(99)']).padStart(9), fmt(values.max).padStart(9), String(values.count ?? '-').padStart(8)].join(' ');
}

/** Tabla de latencias ordenada por p95, para responder "qué es lo que más tarda". */
export function reporte(data, titulo) {
  const metrics = data.metrics;
  const filas = [];
  for (const [key, label] of Object.entries(ENDPOINTS)) {
    const metric = metrics[`lat_${key}`];
    if (metric && metric.values.count > 0) filas.push([label, metric.values]);
  }
  for (const [name, label] of [
    ['mensaje_ack', 'WS: mensaje enviado -> ack'],
    ['mensaje_entrega', 'WS: mensaje enviado -> le llega a otro'],
    ['ws_conexion_ready', 'WS: conexión -> ready'],
  ]) {
    if (metrics[name] && metrics[name].values.count > 0) filas.push([label, metrics[name].values]);
  }
  filas.sort((a, b) => b[1]['p(95)'] - a[1]['p(95)']);

  const pct = name => (metrics[name] ? `${(metrics[name].values.rate * 100).toFixed(2)}%` : '-');
  const lineas = [
    '',
    `=== ${titulo} ===`,
    '',
    ['Qué'.padEnd(40), 'mediana'.padStart(9), 'p95'.padStart(9), 'p99'.padStart(9), 'max'.padStart(9), 'cantidad'.padStart(8)].join(' '),
    ...filas.map(([label, values]) => fila(label, values)),
    '',
    `Pedidos HTTP con error: ${pct('errores_http')}  |  rechazados por rate limit (429): ${metrics.rechazos_429 ? metrics.rechazos_429.values.count : 0}`,
    `Mensajes de chat con error o sin ack: ${pct('mensaje_errores')}`,
    `Pedidos HTTP por segundo (promedio): ${metrics.http_reqs ? metrics.http_reqs.values.rate.toFixed(1) : '-'}`,
    '',
  ];
  return lineas.join('\n');
}
