// Helpers compartidos por los scripts de k6 del entorno QA.
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import http from 'k6/http';

export const GATEWAY = __ENV.GATEWAY_URL || 'http://gateway:8080';
export const WS_URL = GATEWAY.replace(/^http/, 'ws') + '/api/v1/ws';
// Registro directo contra users-service: por el gateway el registro está limitado a 1 por segundo
// por IP y sembrar cientos de usuarios tardaría minutos.
export const USERS_SERVICE = __ENV.USERS_SERVICE_URL || 'http://users-service:80';
export const PASSWORD = 'Password123';

const JWT_SECRET = __ENV.QA_JWT_SECRET || 'qa-discordia-shared-jwt-secret-32-bytes';
const JWT_ISSUER = 'https://gateway.discordia.local';

export function username(index) {
  return `qauser${String(index).padStart(4, '0')}`;
}

function b64url(value) {
  return encoding.b64encode(JSON.stringify(value), 'rawurl');
}

function uuid() {
  const hex = crypto.hexEncode(crypto.randomBytes(16));
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-4${hex.slice(13, 16)}-a${hex.slice(17, 20)}-${hex.slice(20, 32)}`;
}

/**
 * Access token con los mismos claims que emite el gateway, firmado con el secreto de QA. Evita el
 * login (limitado a 1 por segundo por IP): las pruebas miden la app, no el rate limit del login.
 * Los servicios lo aceptan porque el `sid` no figura como revocado.
 */
export function accessToken(user, ttlSeconds = 3600) {
  const now = Math.floor(Date.now() / 1000);
  const header = b64url({alg: 'HS256', typ: 'JWT'});
  const payload = b64url({
    iss: JWT_ISSUER,
    sub: user,
    username: user,
    roles: ['USER'],
    sid: uuid(),
    iat: now,
    exp: now + ttlSeconds,
  });
  const signature = crypto.hmac('sha256', JWT_SECRET, `${header}.${payload}`, 'base64rawurl');
  return `${header}.${payload}.${signature}`;
}

// Cada usuario virtual simula su propia IP. En la vida real cada persona llega desde su red, y el
// gateway limita algunas rutas por IP: sin esto, todos compartirían un mismo límite.
export function clientIp() {
  return `10.${Math.floor(__VU / 250) % 250}.${__VU % 250}.1`;
}

export function authHeaders(token, extra = {}) {
  return {
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      'X-Forwarded-For': clientIp(),
      ...extra,
    },
  };
}

export function newNonce() {
  return uuid();
}

export function get(path, token, name) {
  return http.get(`${GATEWAY}${path}`, {...authHeaders(token), tags: {name: name || path}});
}

export function post(path, body, token, name) {
  return http.post(`${GATEWAY}${path}`, JSON.stringify(body), {
    ...authHeaders(token),
    tags: {name: name || path},
  });
}
