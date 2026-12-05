import type {PublicUserSummary} from '../../server/model/ServerModel';

/**
 * Filtro de disponibilidad del panel de Amigos. Salvo `all`, cada usuario cae
 * en una sola instancia: `busy` es el state `do-not-disturb`, para no duplicar
 * a los que están "ocupados" en En línea.
 */
export type FriendsTab = 'all' | 'online' | 'busy' | 'idle';

/** Grupo de la lista de Amigos: los tabs salvo "Todos", más los desconectados. */
export type AvailabilityGroup = Exclude<FriendsTab, 'all'> | 'offline';

/**
 * Grupo de disponibilidad que le corresponde a un usuario. Los desconectados no tienen tab
 * propio: solo aparecen en "Todos". Invisible se agrupa con ellos, igual que se muestra.
 */
export function availabilityTab(
  user: Pick<PublicUserSummary, 'state'>,
): AvailabilityGroup {
  if (user.state === 'do-not-disturb') {
    return 'busy';
  }
  if (user.state === 'hidden' || user.state === 'offline') {
    return 'offline';
  }
  return user.state;
}

/**
 * Dónde está parado el usuario en el home: un canal de un servidor o una conversación directa.
 * La ruta la refleja en la URL (`/home?serverId=…&channelId=…`) para que un refresh o un link
 * vuelvan al mismo lugar en vez de arrancar en el inicio.
 */
export interface HomeLocation {
  serverId?: string;
  channelId?: string;
  conversationId?: string;
}
