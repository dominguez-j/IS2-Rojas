import {useMemo} from 'react';

import type {
  MemberGroups,
  MessageSearchPage,
  MessageSearchResult,
  ServerDetail,
} from '../model/ServerModel';
import {flattenMemberGroups} from '../model/ServerModel';
import {MessageSearchModalShell} from './MessageSearchModalShell';

type MessageSearchModalProps = {
  server: ServerDetail;
  memberGroups: MemberGroups;
  onSearchMessages: (
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ) => Promise<MessageSearchPage>;
  onClose: () => void;
  onSelectResult: (result: MessageSearchResult) => void;
  /** Color de respaldo para autores cuyo perfil público todavía no llegó. */
  currentUserColor: string;
  currentUserName?: string;
  currentUserInitials?: string;
  currentUserPhoto?: string | null;
};

/**
 * Búsqueda de mensajes dentro de los canales visibles del servidor activo.
 * El backend acota por servidor y permisos; acá solo se elige el texto, el autor
 * y se abre el canal del resultado.
 */
export function MessageSearchModal({
  server,
  memberGroups,
  onSearchMessages,
  onClose,
  onSelectResult,
  currentUserColor,
  currentUserName,
  currentUserInitials,
  currentUserPhoto = null,
}: MessageSearchModalProps) {
  const authorOptions = useMemo(() => {
    const seen = new Set<string>();
    const options = [{label: 'Todos los autores', value: ''}];
    for (const member of flattenMemberGroups(memberGroups)) {
      if (!member.username || seen.has(member.username)) continue;
      seen.add(member.username);
      options.push({
        label: `${member.name} (@${member.username})`,
        value: member.username,
      });
    }
    return options;
  }, [memberGroups]);

  const channelNames = useMemo(() => {
    const names = new Map<string, string>();
    for (const category of server.categories) {
      for (const channel of category.channels) {
        names.set(channel.id, channel.name);
      }
    }
    return names;
  }, [server.categories]);

  return (
    <MessageSearchModalShell
      title="Buscar mensajes"
      subtitle={`En los canales de ${server.name} a los que tenés acceso.`}
      closeLabel="Cerrar búsqueda de mensajes"
      testIDPrefix="message-search"
      searchMessages={onSearchMessages}
      authorOptions={authorOptions}
      resultLocation={result => ({
        icon: 'channelText',
        label: channelNames.get(result.channelId) ?? 'canal',
      })}
      onSelectResult={onSelectResult}
      onClose={onClose}
      currentUserColor={currentUserColor}
      currentUserName={currentUserName}
      currentUserInitials={currentUserInitials}
      currentUserPhoto={currentUserPhoto}
    />
  );
}
