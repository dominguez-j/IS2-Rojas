import type {ApiClient} from '@discordia/api-client';
import type {UserProfileResponse} from '@discordia/contracts';
import {Endpoints} from '@discordia/api-client';

function getSubject(accessToken: string): string | null {
  const payload = accessToken.split('.')[1];
  if (!payload || typeof globalThis.atob !== 'function') {
    return null;
  }

  try {
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const decoded = globalThis.atob(
      base64.padEnd(Math.ceil(base64.length / 4) * 4, '='),
    );
    const claims: unknown = JSON.parse(decoded);
    if (
      typeof claims === 'object' &&
      claims !== null &&
      'sub' in claims &&
      typeof claims.sub === 'string' &&
      claims.sub.length > 0
    ) {
      return claims.sub;
    }
  } catch {
    return null;
  }

  return null;
}

/**
 * El gateway pone el username como `sub` del access token, pero el claim no
 * está verificado del lado del cliente: solo se usa como clave de búsqueda y
 * el username se toma de la respuesta autenticada de `/users/profiles`.
 */
export async function resolveUsernameFromAccessToken(
  client: ApiClient,
  accessToken: string,
): Promise<string | null> {
  const subject = getSubject(accessToken);
  if (!subject) {
    return null;
  }

  const profile = await client.request<UserProfileResponse>(
    Endpoints.users.profile(subject),
    {auth: true},
  );
  return profile?.username?.toLowerCase() ?? null;
}
