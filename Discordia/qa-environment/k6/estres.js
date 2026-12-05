// Prueba de stress: sube la cantidad de usuarios navegando por escalones mientras un grupo fijo
// chatea, para ver dónde la app empieza a degradarse y dónde falla. Corta sola si los errores o la
// latencia se disparan, así no queda castigando a la máquina de más.
//
// Variables: ESCALONES=50,100,200,300,400 (usuarios navegando en cada escalón),
// ESCALON_DURACION=1m, CHAT_VUS=30, CORTE_ERRORES=0.10, CORTE_P95_MS=5000.
//
// `bash qa.sh estres` la corre guardando la serie de tiempo y después arma la tabla por escalón.
import {reporte} from './lib/metricas.js';

export {chat, navegacion} from './lib/flujos.js';

const ESCALONES = (__ENV.ESCALONES || '50,100,200,300,400').split(',').map(Number);
const ESCALON_DURACION = __ENV.ESCALON_DURACION || '1m';
const CHAT_VUS = Number(__ENV.CHAT_VUS || 30);
const CORTE_ERRORES = Number(__ENV.CORTE_ERRORES || 0.1);
const CORTE_P95_MS = Number(__ENV.CORTE_P95_MS || 5000);

const SUBIDA = '20s';
const etapas = ESCALONES.flatMap(target => [
  {duration: SUBIDA, target},
  {duration: ESCALON_DURACION, target},
]);
const segundos = d => Number(d.slice(0, -1)) * (d.endsWith('m') ? 60 : 1);
const duracionTotal = ESCALONES.length * (segundos(SUBIDA) + segundos(ESCALON_DURACION));

export const options = {
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max', 'count'],
  scenarios: {
    navegacion: {
      executor: 'ramping-vus',
      exec: 'navegacion',
      startVUs: 0,
      stages: [...etapas, {duration: '15s', target: 0}],
    },
    chat: {
      executor: 'constant-vus',
      exec: 'chat',
      vus: CHAT_VUS,
      duration: `${duracionTotal}s`,
    },
  },
  thresholds: {
    errores_http: [{threshold: `rate<${CORTE_ERRORES}`, abortOnFail: true, delayAbortEval: '30s'}],
    http_req_duration: [{threshold: `p(95)<${CORTE_P95_MS}`, abortOnFail: true, delayAbortEval: '30s'}],
  },
};

export function handleSummary(data) {
  const fecha = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  const texto = reporte(
    data,
    `Stress: navegación en escalones ${ESCALONES.join(' -> ')} usuarios + ${CHAT_VUS} chateando`,
  );
  return {
    stdout: texto,
    [`/resultados/estres-${fecha}.txt`]: texto,
    [`/resultados/estres-${fecha}.json`]: JSON.stringify(data, null, 2),
  };
}
