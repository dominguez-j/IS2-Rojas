import type {GoogleOAuthClientIds} from '@discordia/config';

/** Client ID que Google exige en la plataforma actual (ver variantes por plataforma). */
export function selectGoogleClientId(
  _ids: GoogleOAuthClientIds,
): string | undefined {
  return undefined;
}
