import type {PresenceStatus} from '@discordia/contracts';
import {colors} from '@discordia/design-system';

import type {
  ServerMember,
  StateStatus,
} from '../../features/server/model/ServerModel';

/**
 * Estado a mostrar de otro usuario: la presencia de Messaging cuando ya se conoce (incluye si
 * está conectado) y, mientras tanto, el estado elegido de su perfil. Invisible se muestra igual
 * que desconectado: a los demás no se les revela la elección.
 */
export function presentedState(
  profileState: StateStatus | undefined,
  presence: PresenceStatus | undefined,
): StateStatus {
  if (presence) return presence;
  if (!profileState || profileState === 'hidden') return 'offline';
  return profileState;
}

export function getMemberStateColor(
  member: ServerMember,
  presence?: PresenceStatus,
): string {
  return getStateColor(presentedState(member.state, presence));
}

/** Un color por cada `StateStatus`. */
export function getStateColor(state: StateStatus): string {
  if (state === 'online') return colors.success;
  if (state === 'idle') return colors.warning;
  if (state === 'do-not-disturb') return colors.danger;
  return colors.pending;
}

export function getMemberStateLabel(
  member: ServerMember,
  presence?: PresenceStatus,
): string {
  return getStateLabel(presentedState(member.state, presence));
}

/** Una etiqueta por cada `StateStatus`. */
export function getStateLabel(state: StateStatus): string {
  if (state === 'idle') return 'Ausente';
  if (state === 'do-not-disturb') return 'No molestar';
  if (state === 'hidden') return 'Invisible';
  if (state === 'offline') return 'Desconectado';
  return 'En línea';
}
