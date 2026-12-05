import type {GoogleOAuthClientIds} from '@discordia/config';

export function selectGoogleClientId(
  ids: GoogleOAuthClientIds,
): string | undefined {
  return ids.androidClientId;
}
