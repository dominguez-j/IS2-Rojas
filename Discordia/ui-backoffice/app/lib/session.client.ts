export type SessionTokens = {
  accessToken: string;
};

type AccessClaims = {
  sub?: string;
  roles?: string[];
  exp?: number;
};

let currentSession: SessionTokens | null = null;

export function readSession(): SessionTokens | null {
  return currentSession;
}

export function writeSession(tokens: SessionTokens) {
  currentSession = { accessToken: tokens.accessToken };
}

export function clearSession() {
  currentSession = null;
}

export function accessClaims(accessToken: string): AccessClaims | null {
  try {
    const encoded = accessToken.split(".")[1];
    if (!encoded) return null;
    const base64 = encoded.replaceAll("-", "+").replaceAll("_", "/");
    const normalized = base64.padEnd(Math.ceil(base64.length / 4) * 4, "=");
    return JSON.parse(atob(normalized)) as AccessClaims;
  } catch {
    return null;
  }
}

export function isStaff(accessToken: string) {
  return accessClaims(accessToken)?.roles?.includes("STAFF") ?? false;
}

export function sessionUsername(accessToken: string) {
  return accessClaims(accessToken)?.sub ?? "staff";
}
