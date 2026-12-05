// Benchmark de mensajería pensado para mostrar en vivo: una fase por cada cantidad de NIVELES, una
// atrás de la otra. En cada fase esa cantidad de usuarios entra al chat por WebSocket (repartidos en
// los primeros ENTRADA segundos) y cada uno manda un mensaje cada INTERVALO segundos hasta que
// termina la fase. Al final imprime la tabla comparativa de las fases.
//
// Las fases no se solapan: entre el fin de una y el arranque de la siguiente quedan la gracia para
// recibir los ack pendientes y un margen para cerrar los sockets. Sin eso, los usuarios de la fase
// anterior siguen conectados y contaminan las entregas de la siguiente.
//
// Cada canal tiene como mucho 10 personas: con más usuarios hay más canales activos, no canales más
// llenos. Así lo único que cambia entre fases es cuánta gente está chateando.
//
// Variables: NIVELES=50,100,500, FASE=12 (segundos por fase), INTERVALO=5, ENTRADA=3. Hacen falta
// tantos usuarios sembrados como el nivel más alto: `USERS=500 bash qa.sh reset`. Para comparar
// corridas conviene FASE=30, que deja más tiempo de régimen después de la conexión.
import exec from 'k6/execution';
import {fail, sleep} from 'k6';
import ws from 'k6/ws';
import {Counter, Rate, Trend} from 'k6/metrics';

import {WS_URL, accessToken, clientIp, get, newNonce, username} from './lib/discordia.js';

const NIVELES = (__ENV.NIVELES || '50,100,500').split(',').map(Number);
const FASE_S = Number(__ENV.FASE || 12);
const INTERVALO_S = Number(__ENV.INTERVALO || 5);
const ENTRADA_S = Number(__ENV.ENTRADA || 3);
// Los de la siembra: 10 servidores con 5 canales de texto.
const SERVERS = 10;
const CANALES = 5;
const POR_CANAL = 10;
// Solo para el título y el nombre del archivo: las réplicas las levanta qa.sh.
const REPLICAS = Number(__ENV.REPLICAS || 1);
// Al terminar la fase cada socket queda abierto este tiempo para recibir los ack pendientes. Lo que
// no llegue cuenta como sin confirmar. Es corto a propósito: un chat que confirma 5 s tarde ya
// funciona mal.
const GRACIA_MS = 5000;
const GRACIA_S = GRACIA_MS / 1000;
// Las fases no pueden pisarse: la gracia de una fase tiene que terminar antes de que arranque la
// siguiente. El margen cubre el tiempo de cierre de los sockets y evita ver 150 o 600 VUs.
const MARGEN_S = 3;
const SEPARACION_S = FASE_S + GRACIA_S + MARGEN_S;

const conexion = new Trend('conexion_ready', true);
const conexionFallida = new Rate('conexion_fallida');
const ack = new Trend('ack', true);
const entrega = new Trend('entrega', true);
const enviados = new Counter('enviados');
const confirmados = new Counter('confirmados');
const rechazados = new Counter('rechazados');
const entregas = new Counter('entregas');
const cortadas = new Counter('cortadas');

const fase = nivel => `usuarios_${nivel}`;

// Un escenario por nivel, cada uno arrancando cuando termina el anterior. k6 etiqueta cada métrica
// con su escenario, y los thresholds que no cortan nada sirven para que el resumen final traiga las
// métricas separadas por fase.
const scenarios = {};
const thresholds = {};
NIVELES.forEach((nivel, i) => {
  scenarios[fase(nivel)] = {
    executor: 'per-vu-iterations',
    vus: nivel,
    iterations: 1,
    startTime: `${i * SEPARACION_S}s`,
    maxDuration: `${SEPARACION_S + 5}s`,
  };
  const condiciones = {
    conexion_ready: 'max>=0', ack: 'max>=0', entrega: 'max>=0', conexion_fallida: 'rate>=0',
    enviados: 'count>=0', confirmados: 'count>=0', rechazados: 'count>=0', entregas: 'count>=0', cortadas: 'count>=0',
  };
  for (const [metrica, condicion] of Object.entries(condiciones)) {
    thresholds[`${metrica}{scenario:${fase(nivel)}}`] = [condicion];
  }
});

export const options = {
  scenarios,
  thresholds,
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max', 'count'],
};

// El servidor k de la siembra lo creó qauser000k. El usuario i es miembro de los servidores
// i, i+1 e i+2 (módulo SERVERS), así que siempre puede escribir en el servidor i % SERVERS.
// canales[k] son los canales de texto del servidor k.
export function setup() {
  const canales = [];
  for (let k = 0; k < SERVERS; k++) {
    const token = accessToken(username(k));
    const servidores = get('/api/v1/servers/', token, 'setup');
    if (servidores.status !== 200) fail(`servidores de ${username(k)}: HTTP ${servidores.status}`);
    const servidor = servidores.json().find(s => s.name === `QA servidor ${k}`);
    if (!servidor) fail(`no está "QA servidor ${k}": corré bash qa.sh seed`);
    const lista = get(`/api/v1/servers/${servidor.serverId}/channels`, token, 'setup').json();
    canales.push(lista.filter(c => c.type === 'TEXT').map(c => c.channelId));
  }
  const maximo = Math.max(...NIVELES);
  if (maximo > SERVERS * CANALES * POR_CANAL) fail(`como mucho ${SERVERS * CANALES * POR_CANAL} usuarios`);
  const ultimo = get('/api/v1/servers/', accessToken(username(maximo - 1)), 'setup');
  if (ultimo.status !== 200 || ultimo.json().length === 0) {
    fail(`${username(maximo - 1)} no está sembrado: corré USERS=${maximo} bash qa.sh reset`);
  }
  return {canales};
}

// Los usuarios de un mismo servidor (i % SERVERS) se reparten de a POR_CANAL en sus canales.
function canalDe(indice, canales) {
  const servidor = indice % SERVERS;
  return canales[servidor][Math.floor(indice / SERVERS / POR_CANAL) % CANALES];
}

export default function ({canales}) {
  const indice = exec.scenario.iterationInTest;
  const nivel = Number(exec.scenario.name.split('_')[1]);
  const user = username(indice);
  const channelId = canalDe(indice, canales);
  // La fase termina a la misma hora para todos, aunque algunos tarden más en conectarse.
  const finFase = exec.scenario.startTime + FASE_S * 1000;
  // Entran escalonados en los primeros ENTRADA segundos, como gente que va llegando, y no todos en el
  // mismo milisegundo: esa avalancha de conexiones taparía lo que se quiere medir.
  sleep((indice / nivel) * ENTRADA_S);
  const pendientes = {};
  const inicio = Date.now();
  let cerramosNosotros = false;

  const res = ws.connect(
    `${WS_URL}?access_token=${accessToken(user)}`,
    {headers: {'X-Forwarded-For': clientIp()}, tags: {name: 'WS /api/v1/ws'}},
    socket => {
      const mandar = () => {
        if (Date.now() >= finFase) return;
        const nonce = newNonce();
        pendientes[nonce] = Date.now();
        enviados.add(1);
        socket.send(JSON.stringify({type: 'message.send', channelId, content: `qa-t=${Date.now()} de ${user}`, nonce}));
      };

      socket.on('message', raw => {
        const frame = JSON.parse(raw);
        if (frame.type === 'ready') {
          conexion.add(Date.now() - inicio);
          socket.send(JSON.stringify({type: 'subscribe', channelId}));
          // Un desfase al azar para que no manden todos en el mismo milisegundo.
          socket.setTimeout(() => {
            mandar();
            socket.setInterval(mandar, INTERVALO_S * 1000);
          }, Math.random() * INTERVALO_S * 1000);
        } else if (frame.type === 'ack' && pendientes[frame.nonce]) {
          ack.add(Date.now() - pendientes[frame.nonce]);
          confirmados.add(1);
          delete pendientes[frame.nonce];
        } else if (frame.type === 'error') {
          rechazados.add(1);
          if (frame.nonce) delete pendientes[frame.nonce];
        } else if (frame.type === 'message.created') {
          const match = /^qa-t=(\d+) de (\S+)/.exec((frame.message || {}).content || '');
          // Solo la entrega a otros: la del propio autor ya se mide con el ack.
          if (match && match[2] !== user) {
            entrega.add(Date.now() - Number(match[1]));
            entregas.add(1);
          }
        }
      });
      // Una conexión que cierra el servidor antes de tiempo no es un error de k6: se cuenta aparte.
      socket.on('close', () => {
        if (!cerramosNosotros) cortadas.add(1);
      });
      socket.setTimeout(() => {
        cerramosNosotros = true;
        socket.close();
      }, Math.max(0, finFase + GRACIA_MS - Date.now()));
    },
  );
  conexionFallida.add(!res || res.status !== 101);
}

const fmt = ms => (ms === undefined ? '-' : ms >= 1000 ? `${(ms / 1000).toFixed(2)} s` : `${Math.round(ms)} ms`);
const pct = (parte, total) => (total ? `${((100 * parte) / total).toFixed(1)}%` : '-');

export function handleSummary(data) {
  const valores = (metrica, nivel) => {
    const m = data.metrics[`${metrica}{scenario:${fase(nivel)}}`];
    return m ? m.values : {};
  };
  const cuenta = (metrica, nivel) => valores(metrica, nivel).count || 0;
  const porFase = NIVELES.map(nivel => ({
    usuarios: nivel,
    por_canal: Math.min(POR_CANAL, Math.ceil(nivel / SERVERS)),
    conexion: valores('conexion_ready', nivel),
    conexion_fallida: valores('conexion_fallida', nivel).rate || 0,
    ack: valores('ack', nivel),
    entrega: valores('entrega', nivel),
    enviados: cuenta('enviados', nivel),
    confirmados: cuenta('confirmados', nivel),
    rechazados: cuenta('rechazados', nivel),
    entregas: cuenta('entregas', nivel),
    cortadas: cuenta('cortadas', nivel),
  }));

  const filas = [
    ['Personas por canal', f => String(f.por_canal)],
    ['Conexiones fallidas', f => pct(f.conexion_fallida, 1)],
    ['Conexiones cortadas', f => pct(f.cortadas, f.usuarios)],
    ['Conexión -> ready (p95)', f => fmt(f.conexion['p(95)'])],
    ['Mensajes enviados', f => String(f.enviados)],
    ['Mensajes confirmados', f => pct(f.confirmados, f.enviados)],
    ['Ack: mediana', f => fmt(f.ack.med)],
    ['Ack: p95', f => fmt(f.ack['p(95)'])],
    ['Ack: p99', f => fmt(f.ack['p(99)'])],
    ['Llega a otro: mediana', f => fmt(f.entrega.med)],
    ['Llega a otro: p95', f => fmt(f.entrega['p(95)'])],
    ['Entregas a otros', f => String(f.entregas)],
  ];
  const ancho = 30;
  const texto = [
    '',
    `Benchmark de mensajería con ${REPLICAS} réplica(s) de messaging: fases de ${FASE_S} s, un mensaje cada ${INTERVALO_S} s por usuario`,
    '',
    ''.padEnd(ancho) + porFase.map(f => `${f.usuarios} usuarios`.padStart(14)).join(''),
    ...filas.map(([nombre, valor]) => nombre.padEnd(ancho) + porFase.map(f => valor(f).padStart(14)).join('')),
    '',
  ].join('\n');

  const fecha = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  return {
    stdout: texto,
    [`/resultados/mensajes-${REPLICAS}-replicas-${fecha}.txt`]: texto,
    [`/resultados/mensajes-${REPLICAS}-replicas-${fecha}.json`]: JSON.stringify(
      {replicas: REPLICAS, fase_s: FASE_S, intervalo_s: INTERVALO_S, fases: porFase},
      null,
      2,
    ),
  };
}
