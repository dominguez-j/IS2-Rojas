// Prueba de la caché de permisos de messaging-service (ADR-016).
//
// 1. Caché fría vs caliente: varios miembros mandan su primer mensaje con la caché vacía (Messaging
//    tiene que preguntarle a server-service), después varios seguidos (la respuesta ya está en
//    Redis) y uno más pasado el TTL de 30 s (vuelve a preguntar).
// 2. Cambio de permisos y envío inmediato: el dueño le quita a un miembro el permiso de escribir y
//    el miembro sigue mandando mensajes cada 250 ms. Se mide cuánto tarda en rechazarlo y cuántos
//    mensajes se aceptaron mientras tanto; después se devuelve el permiso y se mide lo mismo.
//    El escenario: en un canal dedicado, @everyone puede leer pero no escribir, y el miembro escribe
//    gracias a un rol propio de la prueba. Se prueban cuatro formas de quitarle el permiso: sacarle
//    el rol, editar los permisos del rol, silenciarlo y sobrescribir el rol en ese canal.
//
// `bash qa.sh cache` vacía la caché de Redis antes de correrla, para que la primera medición sea
// realmente en frío.
import {fail, sleep} from 'k6';
import http from 'k6/http';
import {Counter, Trend} from 'k6/metrics';
import ws from 'k6/ws';

import {GATEWAY, WS_URL, accessToken, authHeaders, get, newNonce, username} from './lib/discordia.js';

const MIEMBROS = Number(__ENV.MIEMBROS || 10);
const CALIENTES = 5;
const TTL_MS = 35000;
const INTERVALO_MS = 250;
// Si en este tiempo el cambio no se aplicó, se corta y se informa como "no se aplicó".
const LIMITE_MS = Number(__ENV.LIMITE_MS || 45000);

const fria = new Trend('cache_fria', true);
const caliente = new Trend('cache_caliente', true);
const vencida = new Trend('cache_vencida', true);

const CAMBIOS = {
  quitar_rol: 'Sacarle el rol al miembro',
  editar_rol: 'Quitarle send_messages al rol',
  silencio: 'Silenciar al miembro',
  canal: 'Quitarle send_messages al rol en el canal',
};
const LEER = ['view_channels'];
const ESCRIBIR = ['view_channels', 'send_messages'];
const metricasCambio = Object.fromEntries(
  Object.keys(CAMBIOS).map(clave => [
    clave,
    {
      aplica: new Trend(`aplica_${clave}`, true),
      aceptados: new Counter(`aceptados_${clave}`),
      revierte: new Trend(`revierte_${clave}`, true),
      sinAplicar: new Counter(`sin_aplicar_${clave}`),
    },
  ]),
);

export const options = {
  scenarios: {
    cache: {executor: 'per-vu-iterations', vus: MIEMBROS, iterations: 1, exec: 'cache', maxDuration: '3m'},
    cambios: {
      executor: 'per-vu-iterations',
      vus: 1,
      iterations: 1,
      exec: 'cambios',
      startTime: '60s',
      maxDuration: '6m',
    },
  },
  summaryTrendStats: ['med', 'p(95)', 'max'],
};

function ok(response, que) {
  if (response.status >= 300) fail(`${que}: HTTP ${response.status} ${response.body}`);
  return response;
}

function patch(path, body, token) {
  return http.patch(`${GATEWAY}${path}`, JSON.stringify(body), authHeaders(token));
}

// El servidor 0 de la siembra: su dueño es qauser0000 y los demás miembros solo tienen @everyone.
// Su último canal queda para la prueba de permisos; la de caché usa los demás.
export function setup() {
  const owner = username(0);
  const token = accessToken(owner);
  const servidores = ok(get('/api/v1/servers/', token), 'listar servidores').json();
  const servidor = servidores.find(s => s.name === 'QA servidor 0') || fail('no está "QA servidor 0": corré bash qa.sh seed');
  const serverId = servidor.serverId;
  const canales = ok(get(`/api/v1/servers/${serverId}/channels`, token), 'canales')
    .json()
    .filter(c => c.type === 'TEXT')
    .map(c => c.channelId);
  if (canales.length < 2) fail('hacen falta al menos 2 canales de texto');
  const miembros = ok(get(`/api/v1/servers/${serverId}/members`, token), 'miembros')
    .json()
    .map(m => m.username)
    .filter(u => u !== owner);
  if (miembros.length < MIEMBROS + 1) fail(`hacen falta ${MIEMBROS + 1} miembros y hay ${miembros.length}`);
  const roles = ok(get(`/api/v1/servers/${serverId}/roles`, token), 'roles').json();
  const everyone = roles.find(r => r.name === '@everyone');

  // Un rol nuevo en cada corrida: un override de una corrida anterior taparía los permisos
  // globales del rol y la prueba de editarlo no mediría nada. teardown lo borra.
  const canalPermisos = canales[canales.length - 1];
  const miembro = miembros[MIEMBROS];
  const rol = ok(
    http.post(
      `${GATEWAY}/api/v1/servers/${serverId}/roles`,
      JSON.stringify({name: `qa-escritor-${Date.now().toString(36)}`, color: '#5B6EF5', permissions: ESCRIBIR}),
      authHeaders(token),
    ),
    'crear rol',
  ).json();
  ok(
    patch(`/api/v1/servers/channels/${canalPermisos}/roles/${everyone.roleId}/permissions`, {permissions: LEER}, token),
    '@everyone sin escribir en el canal de prueba',
  );
  ok(
    http.post(`${GATEWAY}/api/v1/servers/${serverId}/members/${miembro}/roles/${rol.roleId}`, null, authHeaders(token)),
    'dar el rol al miembro',
  );
  return {
    owner,
    serverId,
    canales: canales.slice(0, -1),
    miembros,
    permisos: {channelId: canalPermisos, miembro, roleId: rol.roleId, everyone: everyone.roleId, everyonePermisos: everyone.permissions},
  };
}

// Cada VU es un miembro distinto, en un canal distinto si hay, para que ninguna clave de la caché
// se comparta con otra medición.
export function cache(data) {
  const user = data.miembros[__VU - 1];
  const channelId = data.canales[(__VU - 1) % data.canales.length];
  const pendientes = {};
  let enviados = 0;

  ws.connect(`${WS_URL}?access_token=${accessToken(user)}`, null, socket => {
    const enviar = () => {
      const nonce = newNonce();
      pendientes[nonce] = Date.now();
      socket.send(JSON.stringify({type: 'message.send', channelId, content: `qa-cache ${enviados} de ${user}`, nonce}));
    };
    socket.on('message', raw => {
      const frame = JSON.parse(raw);
      if (frame.type === 'ready') {
        enviar();
      } else if ((frame.type === 'ack' || frame.type === 'error') && pendientes[frame.nonce]) {
        const duracion = Date.now() - pendientes[frame.nonce];
        delete pendientes[frame.nonce];
        if (frame.type === 'error') console.error(`${user}: ${raw}`);
        enviados++;
        if (enviados === 1) fria.add(duracion);
        else if (enviados <= 1 + CALIENTES) caliente.add(duracion);
        else {
          vencida.add(duracion);
          socket.close();
          return;
        }
        if (enviados <= CALIENTES) enviar();
        else socket.setTimeout(enviar, TTL_MS);
      }
    });
    socket.setTimeout(() => socket.close(), TTL_MS + 30000);
  });
}

// Qué se hace para quitar y devolver el permiso de escribir en cada caso.
function acciones(data) {
  const token = accessToken(data.owner);
  const {channelId, miembro, roleId} = data.permisos;
  const servidor = `${GATEWAY}/api/v1/servers/${data.serverId}`;
  const rolDelMiembro = `${servidor}/members/${miembro}/roles/${roleId}`;
  const canalPath = `/api/v1/servers/channels/${channelId}/roles/${roleId}/permissions`;
  return {
    quitar_rol: {
      quitar: () => ok(http.del(rolDelMiembro, null, authHeaders(token)), 'sacar el rol'),
      devolver: () => ok(http.post(rolDelMiembro, null, authHeaders(token)), 'devolver el rol'),
    },
    editar_rol: {
      quitar: () => ok(patch(`/api/v1/servers/${data.serverId}/roles/${roleId}`, {permissions: LEER}, token), 'editar el rol'),
      devolver: () => ok(patch(`/api/v1/servers/${data.serverId}/roles/${roleId}`, {permissions: ESCRIBIR}, token), 'restaurar el rol'),
    },
    silencio: {
      quitar: () =>
        ok(http.post(`${servidor}/mutes`, JSON.stringify({username: miembro, durationSeconds: 600}), authHeaders(token)), 'silenciar'),
      devolver: () => ok(http.del(`${servidor}/mutes/${miembro}`, null, authHeaders(token)), 'quitar silencio'),
    },
    canal: {
      quitar: () => ok(patch(canalPath, {permissions: LEER}, token), 'override sin escribir'),
      devolver: () => ok(patch(canalPath, {permissions: ESCRIBIR}, token), 'override con escribir'),
    },
  };
}

// Un miembro que no participó de la prueba de caché, conectado a un canal, mientras el dueño le
// quita y le devuelve el permiso de escribir con cada mecanismo.
export function cambios(data) {
  const user = data.permisos.miembro;
  const channelId = data.permisos.channelId;
  const pasos = acciones(data);
  const orden = Object.keys(CAMBIOS);
  let actual = 0;
  let fase = 'calentar';
  let desde = 0;
  let aceptados = 0;
  const pendientes = {};

  ws.connect(`${WS_URL}?access_token=${accessToken(user)}`, null, socket => {
    const enviar = () => {
      const nonce = newNonce();
      pendientes[nonce] = true;
      socket.send(JSON.stringify({type: 'message.send', channelId, content: `qa-permisos ${fase} de ${user}`, nonce}));
    };
    const siguiente = () => {
      actual++;
      if (actual >= orden.length) socket.close();
      else {
        fase = 'calentar';
        enviar();
      }
    };
    socket.on('message', raw => {
      const frame = JSON.parse(raw);
      if (frame.type === 'ready') return enviar();
      if ((frame.type !== 'ack' && frame.type !== 'error') || !pendientes[frame.nonce]) return;
      delete pendientes[frame.nonce];
      const aceptado = frame.type === 'ack';
      const m = metricasCambio[orden[actual]];

      if (fase === 'calentar') {
        // El primer envío deja la autorización en la caché; recién ahí se cambia el permiso.
        if (!aceptado) fail(`antes de cambiar nada el envío falló: ${raw}`);
        pasos[orden[actual]].quitar();
        desde = Date.now();
        aceptados = 0;
        fase = 'esperar_rechazo';
        return enviar();
      }
      if (fase === 'esperar_rechazo') {
        if (!aceptado) {
          m.aplica.add(Date.now() - desde);
          m.aceptados.add(aceptados);
        } else {
          aceptados++;
          if (Date.now() - desde < LIMITE_MS) return socket.setTimeout(enviar, INTERVALO_MS);
          m.sinAplicar.add(1);
          m.aceptados.add(aceptados);
        }
        pasos[orden[actual]].devolver();
        desde = Date.now();
        fase = 'esperar_permiso';
        return enviar();
      }
      if (fase === 'esperar_permiso') {
        if (aceptado) {
          m.revierte.add(Date.now() - desde);
          return siguiente();
        }
        if (Date.now() - desde < LIMITE_MS) return socket.setTimeout(enviar, INTERVALO_MS);
        console.error(`${orden[actual]}: el permiso devuelto no se aplicó en ${LIMITE_MS} ms`);
        return siguiente();
      }
    });
    socket.setTimeout(() => socket.close(), 5 * 60000);
  });
}

// Deja el servidor como estaba: sin el rol de la prueba y con @everyone escribiendo en el canal.
export function teardown(data) {
  const token = accessToken(data.owner);
  const {channelId, miembro, roleId, everyone, everyonePermisos} = data.permisos;
  http.del(`${GATEWAY}/api/v1/servers/${data.serverId}/mutes/${miembro}`, null, authHeaders(token));
  http.del(`${GATEWAY}/api/v1/servers/${data.serverId}/roles/${roleId}`, null, authHeaders(token));
  patch(`/api/v1/servers/channels/${channelId}/roles/${everyone}/permissions`, {permissions: everyonePermisos}, token);
  sleep(1);
}

const fmt = ms => (ms === undefined ? '-' : ms >= 1000 ? `${(ms / 1000).toFixed(2)} s` : `${Math.round(ms)} ms`);
const valor = (data, nombre, stat) => (data.metrics[nombre] ? data.metrics[nombre].values[stat] : undefined);

export function handleSummary(data) {
  const modo = __ENV.CACHE === 'true' ? 'CON caché' : __ENV.CACHE === 'false' ? 'SIN caché' : '';
  const lineas = ['', `=== ${modo}: primer mensaje vs siguientes ===`, ''];
  lineas.push(`${'Mensaje'.padEnd(46)}${'mediana'.padStart(10)}${'p95'.padStart(10)}${'max'.padStart(10)}`);
  for (const [nombre, que] of [
    ['cache_fria', 'Primer mensaje de cada usuario'],
    ['cache_caliente', `Siguientes ${CALIENTES} seguidos`],
    ['cache_vencida', 'Uno más, 35 s después (TTL vencido)'],
  ]) {
    lineas.push(
      `${que.padEnd(46)}${fmt(valor(data, nombre, 'med')).padStart(10)}${fmt(valor(data, nombre, 'p(95)')).padStart(10)}${fmt(valor(data, nombre, 'max')).padStart(10)}`,
    );
  }
  lineas.push('', `=== ${modo}: cambio de permisos y envío inmediato (un mensaje cada 250 ms) ===`, '');
  lineas.push(`${'Cambio'.padEnd(52)}${'se aplica en'.padStart(14)}${'aceptados'.padStart(11)}${'se revierte en'.padStart(16)}`);
  for (const [clave, que] of Object.entries(CAMBIOS)) {
    const sinAplicar = valor(data, `sin_aplicar_${clave}`, 'count');
    const aplica = sinAplicar ? `> ${fmt(LIMITE_MS)}` : fmt(valor(data, `aplica_${clave}`, 'max'));
    const aceptados = valor(data, `aceptados_${clave}`, 'count');
    lineas.push(
      `${que.padEnd(52)}${aplica.padStart(14)}${String(aceptados === undefined ? '-' : aceptados).padStart(11)}${fmt(valor(data, `revierte_${clave}`, 'max')).padStart(16)}`,
    );
  }
  lineas.push(
    '',
    '"aceptados" = mensajes que entraron después de quitar el permiso, antes de que se aplicara.',
    '',
  );
  const texto = lineas.join('\n');
  const stamp = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  return {stdout: texto, [`/resultados/cache-${__ENV.CACHE === 'true' ? 'con' : 'sin'}-${stamp}.txt`]: texto, [`/resultados/cache-${__ENV.CACHE === 'true' ? 'con' : 'sin'}-${stamp}.json`]: JSON.stringify(data)};
}
