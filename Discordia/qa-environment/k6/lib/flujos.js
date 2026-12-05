// Comportamientos de usuario que comparten las pruebas de carga y de stress.
//
// - navegacion: entra, lista sus servidores, abre uno (detalle, canales, miembros, leídos) y lee
//   los mensajes de un canal, con pausas como una persona.
// - chat: queda conectado por WebSocket a un canal y manda un mensaje cada CHAT_INTERVALO
//   segundos. Mide cuánto tarda el `ack` y cuánto tarda en llegarle el mensaje a los demás.
import {check, sleep} from 'k6';
import ws from 'k6/ws';

import {WS_URL, accessToken, get, newNonce, username} from './discordia.js';
import {mensajeAck, mensajeEntrega, mensajeErrores, track, wsConexion} from './metricas.js';

const USERS = Number(__ENV.USERS || 200);
const CHAT_INTERVALO = Number(__ENV.CHAT_INTERVALO || 5);
// Cada conexión de chat dura esto y después se reconecta, como alguien que entra y sale.
const SESION_CHAT_MS = 60000;

const random = items => items[Math.floor(Math.random() * items.length)];
const pausa = () => sleep(1 + Math.random() * 2);

// Cada VU es siempre el mismo usuario. Navegación y chat usan rangos distintos para que el rate
// limit por usuario del gateway no mezcle las dos cosas.
function userOf(offset) {
  return username((offset + __VU - 1) % USERS);
}

function canalesDe(token) {
  const servidores = track('servidores', get('/api/v1/servers/', token, 'GET /servers/'));
  if (servidores.status !== 200 || servidores.json().length === 0) return null;
  const serverId = random(servidores.json()).serverId;
  const canales = track('canales', get(`/api/v1/servers/${serverId}/channels`, token, 'GET /servers/{id}/channels'));
  if (canales.status !== 200) return null;
  const texto = canales.json().filter(c => c.type === 'TEXT');
  return texto.length ? {serverId, canales: texto.map(c => c.channelId)} : null;
}

export function navegacion() {
  const token = accessToken(userOf(0));
  const elegido = canalesDe(token);
  if (!elegido) {
    pausa();
    return;
  }
  const {serverId, canales} = elegido;
  pausa();
  track('servidor', get(`/api/v1/servers/${serverId}`, token, 'GET /servers/{id}'));
  track('canales_agrupados', get(`/api/v1/servers/${serverId}/channels/grouped`, token, 'GET /servers/{id}/channels/grouped'));
  track('miembros', get(`/api/v1/servers/${serverId}/members`, token, 'GET /servers/{id}/members'));
  track('lecturas', get(`/api/v1/channels/read-states?serverId=${serverId}`, token, 'GET /channels/read-states'));
  pausa();
  const mensajes = track('mensajes', get(`/api/v1/channels/${random(canales)}/messages`, token, 'GET /channels/{id}/messages'));
  check(mensajes, {'lee los mensajes': r => r.status === 200});
  pausa();
  track('conversaciones', get('/api/v1/conversations', token, 'GET /conversations'));
  pausa();
}

export function chat() {
  const user = userOf(100);
  const token = accessToken(user);
  const elegido = canalesDe(token);
  if (!elegido) {
    sleep(5);
    return;
  }
  // Todos los del mismo servidor usan su primer canal, así cada mensaje tiene a quién llegarle.
  const channelId = elegido.canales[0];
  const enviados = {};
  const inicio = Date.now();

  ws.connect(`${WS_URL}?access_token=${token}`, {tags: {name: 'WS /api/v1/ws'}}, socket => {
    socket.on('message', raw => {
      const frame = JSON.parse(raw);
      if (frame.type === 'ready') {
        wsConexion.add(Date.now() - inicio);
        socket.send(JSON.stringify({type: 'subscribe', channelId}));
        socket.setInterval(() => {
          const nonce = newNonce();
          enviados[nonce] = Date.now();
          socket.send(JSON.stringify({type: 'message.send', channelId, content: `qa-t=${Date.now()} de ${user}`, nonce}));
        }, CHAT_INTERVALO * 1000);
      } else if (frame.type === 'ack' && enviados[frame.nonce]) {
        mensajeAck.add(Date.now() - enviados[frame.nonce]);
        mensajeErrores.add(false);
        delete enviados[frame.nonce];
      } else if (frame.type === 'error') {
        mensajeErrores.add(true);
        if (frame.nonce) delete enviados[frame.nonce];
      } else if (frame.type === 'message.created') {
        const message = frame.message || {};
        const match = /^qa-t=(\d+) de (\S+)/.exec(message.content || '');
        // Solo cuenta la entrega a otros: la propia ya se mide con el ack.
        if (match && match[2] !== user) mensajeEntrega.add(Date.now() - Number(match[1]));
      }
    });
    socket.setTimeout(() => {
      // Lo que nunca recibió ack cuenta como error.
      Object.keys(enviados).forEach(() => mensajeErrores.add(true));
      socket.close();
    }, SESION_CHAT_MS);
  });
}

