import {mapUserProfileStateToState} from '@discordia/contracts';
import type {UserProfile, UserProfileResponse} from '@discordia/contracts';

/**
 * Traduce la respuesta real de `GET/PATCH /users/profiles/{username}` al
 * `UserProfile` que consume el cliente: alias, descripción, `state` y
 * `statusText` vienen del backend.
 *
 * El repository agrega `photo` y `fallbackColor` desde el GET de avatar.
 */
export function mapUserProfileResponse(
  response: UserProfileResponse,
): UserProfile {
  const {state} = mapUserProfileStateToState(response.state);

  return {
    profileId: response.profileId,
    username: response.username,
    alias: response.alias,
    email: response.email ?? '',
    description: response.description,
    photo: '',
    createdAt: response.metadata.createdAt,
    statusText: response.statusText ?? '',
    state,
    ...(response.stateSource ? {stateSource: response.stateSource} : {}),
  };
}
