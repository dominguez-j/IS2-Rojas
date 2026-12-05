// Carga datos de prueba en el entorno QA: usuarios, servidores con canales, membresías y mensajes.
// Con la base vacía todo parece rápido; con datos las consultas se parecen más a las reales.
//
// Variables (con sus valores por defecto): USERS=200, SERVERS=10, CHANNELS=5 (de texto por
// servidor), SERVERS_PER_USER=3, MESSAGES=3000. Pensado para una base recién creada:
// `bash qa.sh reset` la vacía y vuelve a sembrar.
import {check, fail} from 'k6';
import http from 'k6/http';
import ws from 'k6/ws';

import {
  PASSWORD,
  USERS_SERVICE,
  WS_URL,
  accessToken,
  newNonce,
  post,
  username,
} from './lib/discordia.js';

const USERS = Number(__ENV.USERS || 200);
const SERVERS = Number(__ENV.SERVERS || 10);
const CHANNELS = Number(__ENV.CHANNELS || 5);
const SERVERS_PER_USER = Math.min(Number(__ENV.SERVERS_PER_USER || 3), SERVERS);
const MESSAGES = Number(__ENV.MESSAGES || 3000);
const MESSAGES_PER_BATCH = 25;

export const options = {
  setupTimeout: '30m',
  scenarios: {
    messages: {
      executor: 'shared-iterations',
      vus: Math.min(20, USERS, Math.ceil(MESSAGES / MESSAGES_PER_BATCH)),
      iterations: Math.ceil(MESSAGES / MESSAGES_PER_BATCH),
      maxDuration: '30m',
    },
  },
  summaryTrendStats: ['avg', 'p(95)', 'max'],
};

function register(index) {
  const user = username(index);
  const response = http.post(
    `${USERS_SERVICE}/api/v1/users/`,
    JSON.stringify({email: `${user}@qa.test`, username: user, password: PASSWORD}),
    {headers: {'Content-Type': 'application/json'}, tags: {name: 'seed: registro'}},
  );
  // 409: el usuario ya existía de una siembra anterior.
  if (response.status !== 201 && response.status !== 409) {
    fail(`registro de ${user}: HTTP ${response.status} ${response.body}`);
  }
}

function serversOf(index) {
  return Array.from({length: SERVERS_PER_USER}, (_, offset) => (index + offset) % SERVERS);
}

export function setup() {
  for (let i = 0; i < USERS; i++) {
    register(i);
  }

  // El servidor k lo crea el usuario k, que queda como dueño y miembro.
  const servers = [];
  for (let k = 0; k < SERVERS; k++) {
    const token = accessToken(username(k));
    const created = post('/api/v1/servers/', {name: `QA servidor ${k}`}, token, 'seed: crear servidor');
    if (created.status !== 201) fail(`crear servidor ${k}: HTTP ${created.status} ${created.body}`);
    const serverId = created.json('serverId');
    const channels = [];
    for (let c = 0; c < CHANNELS; c++) {
      const channel = post(
        '/api/v1/servers/channels',
        {serverId, name: `qa-canal-${c}`, type: 'TEXT'},
        token,
        'seed: crear canal',
      );
      if (channel.status !== 201) fail(`crear canal: HTTP ${channel.status} ${channel.body}`);
      channels.push(channel.json('channelId'));
    }
    const invitation = post(
      `/api/v1/servers/${serverId}/invitations`,
      {},
      token,
      'seed: crear invitación',
    );
    if (invitation.status !== 201) fail(`invitación: HTTP ${invitation.status} ${invitation.body}`);
    servers.push({serverId, owner: k, channels, invitation: invitation.json('token')});
  }

  for (let i = 0; i < USERS; i++) {
    const token = accessToken(username(i));
    for (const k of serversOf(i)) {
      if (servers[k].owner === i) continue;
      const joined = post(
        `/api/v1/servers/invitations/${servers[k].invitation}/join`,
        {},
        token,
        'seed: unirse a servidor',
      );
      // 409: ya era miembro.
      check(joined, {'se unió al servidor': r => r.status < 300 || r.status === 409});
    }
  }

  return {servers: servers.map(({serverId, channels}) => ({serverId, channels}))};
}

// Cada iteración es un usuario que manda una tanda de mensajes por WebSocket, como el cliente:
// espera el `ack` de cada uno antes de mandar el siguiente.
export default function (data) {
  const index = (__ITER * 7 + __VU) % USERS;
  const user = username(index);
  const server = data.servers[serversOf(index)[__ITER % SERVERS_PER_USER]];
  const channelId = server.channels[__ITER % server.channels.length];
  const token = accessToken(user);
  let sent = 0;

  ws.connect(`${WS_URL}?access_token=${token}`, {tags: {name: 'seed: websocket'}}, socket => {
    const sendNext = () => {
      if (sent >= MESSAGES_PER_BATCH) {
        socket.close();
        return;
      }
      sent++;
      socket.send(
        JSON.stringify({
          type: 'message.send',
          channelId,
          content: `Mensaje de prueba ${sent} de ${user}`,
          nonce: newNonce(),
        }),
      );
    };
    socket.on('message', raw => {
      const frame = JSON.parse(raw);
      if (frame.type === 'ready') sendNext();
      else if (frame.type === 'ack') sendNext();
      else if (frame.type === 'error') {
        console.error(`${user}: ${raw}`);
        socket.close();
      }
    });
    socket.setTimeout(() => socket.close(), 60000);
  });
}

export function handleSummary(data) {
  const servers = data.setup_data ? data.setup_data.servers.length : 0;
  const sent = data.metrics.ws_msgs_sent ? data.metrics.ws_msgs_sent.values.count : 0;
  return {
    stdout:
      `\nSiembra lista: ${USERS} usuarios (qauser0000..), ${servers} servidores con ${CHANNELS} ` +
      `canales y ~${sent} mensajes. Contraseña de todos: ${PASSWORD}\n`,
  };
}
