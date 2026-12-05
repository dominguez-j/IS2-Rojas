// Prueba de carga: una cantidad fija de usuarios usando la app al mismo tiempo, navegando y
// chateando en paralelo (los comportamientos están en lib/flujos.js). Da la línea de base de
// latencia de cada endpoint y de los mensajes de chat.
//
// Variables: NAV_VUS=40, CHAT_VUS=30, DURACION=3m, CHAT_INTERVALO=5 (segundos entre mensajes),
// USERS=200 (los que sembró seed.js).
import {reporte} from './lib/metricas.js';

export {chat, navegacion} from './lib/flujos.js';

const NAV_VUS = Number(__ENV.NAV_VUS || 40);
const CHAT_VUS = Number(__ENV.CHAT_VUS || 30);
const DURACION = __ENV.DURACION || '3m';

export const options = {
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max', 'count'],
  scenarios: {
    navegacion: {
      executor: 'ramping-vus',
      exec: 'navegacion',
      startVUs: 0,
      stages: [
        {duration: '30s', target: NAV_VUS},
        {duration: DURACION, target: NAV_VUS},
        {duration: '15s', target: 0},
      ],
    },
    chat: {
      executor: 'constant-vus',
      exec: 'chat',
      vus: CHAT_VUS,
      duration: DURACION,
      startTime: '30s',
    },
  },
};

export function handleSummary(data) {
  const fecha = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  const texto = reporte(data, `Carga: ${NAV_VUS} navegando + ${CHAT_VUS} chateando durante ${DURACION}`);
  return {
    stdout: texto,
    [`/resultados/carga-${fecha}.txt`]: texto,
    [`/resultados/carga-${fecha}.json`]: JSON.stringify(data, null, 2),
  };
}
