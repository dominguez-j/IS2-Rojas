import {
  clearSession,
  isStaff,
  readSession,
  writeSession,
  type SessionTokens,
} from "./session.client";

const API_URL = (import.meta.env.VITE_API_URL ?? "http://localhost:8080").replace(/\/$/, "");
const AUTH_URL = (import.meta.env.VITE_AUTH_URL ?? API_URL).replace(/\/$/, "");

type LoginResponse = SessionTokens & {
  tokenType: string;
  expiresIn: number;
  refreshExpiresIn: number;
};

type TwoFactorChallengeResponse = {
  twoFactorRequired: true;
  challengeToken: string;
  expiresIn: number;
};

export type LoginOutcome =
  | { status: "authenticated" }
  | { status: "two-factor-required"; challengeToken: string };

const BACKOFFICE_HEADERS = { "X-Client": "backoffice" };
let refreshPromise: Promise<SessionTokens> | null = null;

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

async function responseError(response: Response) {
  try {
    const body = (await response.json()) as { detail?: string; error?: string };
    return body.detail ?? body.error ?? `La operación falló (${response.status}).`;
  } catch {
    return `La operación falló (${response.status}).`;
  }
}

function isTwoFactorChallenge(
  response: LoginResponse | TwoFactorChallengeResponse,
): response is TwoFactorChallengeResponse {
  return "twoFactorRequired" in response && response.twoFactorRequired;
}

async function requestRefresh(): Promise<SessionTokens> {
  const response = await fetch(`${AUTH_URL}/api/v1/auth/refresh`, {
    method: "POST",
    credentials: "include",
    headers: BACKOFFICE_HEADERS,
  });
  if (!response.ok) {
    if ([400, 401, 403].includes(response.status)) {
      clearSession();
      throw new ApiError(401, "La sesión venció. Volvé a ingresar.");
    }
    throw new ApiError(
      response.status,
      "No pudimos renovar la sesión. Intentá nuevamente en unos segundos.",
    );
  }
  const tokens = (await response.json()) as LoginResponse;
  if (!isStaff(tokens.accessToken)) {
    clearSession();
    await revokeRefreshToken();
    throw new ApiError(403, "Esta cuenta ya no tiene acceso de staff.");
  }
  writeSession(tokens);
  return tokens;
}

async function refreshSession(): Promise<SessionTokens> {
  if (!refreshPromise) {
    refreshPromise = requestRefresh().finally(() => {
      refreshPromise = null;
    });
  }
  return refreshPromise;
}

export async function restoreSession(): Promise<SessionTokens | null> {
  const current = readSession();
  if (current) return current;
  try {
    return await refreshSession();
  } catch (error) {
    if (error instanceof ApiError && [401, 403].includes(error.status)) return null;
    throw error;
  }
}

export async function login(identifier: string, password: string): Promise<LoginOutcome> {
  const response = await fetch(`${AUTH_URL}/api/v1/auth/login`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json", ...BACKOFFICE_HEADERS },
    body: JSON.stringify({ identifier, password }),
  });
  if (!response.ok) throw new ApiError(response.status, await responseError(response));
  const result = (await response.json()) as LoginResponse | TwoFactorChallengeResponse;
  if (isTwoFactorChallenge(result)) {
    return { status: "two-factor-required", challengeToken: result.challengeToken };
  }
  await acceptStaffSession(result);
  return { status: "authenticated" };
}

export async function completeTwoFactor(challengeToken: string, code: string) {
  const response = await fetch(`${AUTH_URL}/api/v1/auth/two-factor`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json", ...BACKOFFICE_HEADERS },
    body: JSON.stringify({ challengeToken, code }),
  });
  if (!response.ok) throw new ApiError(response.status, await responseError(response));
  const tokens = (await response.json()) as LoginResponse;
  await acceptStaffSession(tokens);
}

async function acceptStaffSession(tokens: LoginResponse) {
  if (!isStaff(tokens.accessToken)) {
    await revokeRefreshToken();
    throw new ApiError(403, "Esta cuenta no tiene acceso de staff.");
  }
  writeSession(tokens);
}

export async function logout() {
  clearSession();
  await revokeRefreshToken();
}

async function revokeRefreshToken() {
  try {
    await fetch(`${AUTH_URL}/api/v1/auth/logout`, {
      method: "POST",
      credentials: "include",
      headers: BACKOFFICE_HEADERS,
    });
  } catch {
    // La sesión local se elimina incluso si el gateway no está disponible.
  }
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const session = readSession() ?? (await restoreSession());
  if (!session) throw new ApiError(401, "Necesitás iniciar sesión.");

  let response = await authenticatedFetch(path, session.accessToken, init);
  if (response.status === 401) {
    const latest = readSession();
    const active =
      latest && latest.accessToken !== session.accessToken ? latest : await refreshSession();
    response = await authenticatedFetch(path, active.accessToken, init);
  }
  if (!response.ok) throw new ApiError(response.status, await responseError(response));
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

function authenticatedFetch(path: string, accessToken: string, init: RequestInit) {
  const headers = new Headers(init.headers);
  headers.set("Authorization", `Bearer ${accessToken}`);
  if (init.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  return fetch(`${API_URL}${path}`, { ...init, credentials: "include", headers });
}
