import {useMemo} from 'react';

import type {
  DirectMessageConversation,
  DirectMessageSearchPage,
  DirectMessageSearchResult,
} from '../../server/model/ServerModel';
import {MessageSearchModalShell} from '../../server/view/MessageSearchModalShell';

type DmMessageSearchModalProps = {
  conversation: DirectMessageConversation;
  /** Username propio para ofrecerlo también como autor. */
  currentUsername?: string | null;
  currentUserColor: string;
  currentUserName?: string;
  currentUserInitials?: string;
  currentUserPhoto?: string | null;
  onSearchMessages: (
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ) => Promise<DirectMessageSearchPage>;
  onClose: () => void;
  onSelectResult: (result: DirectMessageSearchResult) => void;
};

/** Busca mensajes dentro de la conversación abierta y abre el resultado elegido. */
export function DmMessageSearchModal({
  conversation,
  currentUsername,
  currentUserColor,
  currentUserName,
  currentUserInitials,
  currentUserPhoto = null,
  onSearchMessages,
  onClose,
  onSelectResult,
}: DmMessageSearchModalProps) {
  const authorOptions = useMemo(() => {
    const options = [{label: 'Todos los autores', value: ''}];
    if (currentUsername && currentUsername !== conversation.username) {
      options.push({
        label: `${currentUserName ?? currentUsername} (@${currentUsername})`,
        value: currentUsername,
      });
    }
    if (conversation.username) {
      options.push({
        label: `${conversation.name} (@${conversation.username})`,
        value: conversation.username,
      });
    }
    return options;
  }, [
    conversation.name,
    conversation.username,
    currentUserName,
    currentUsername,
  ]);

  return (
    <MessageSearchModalShell
      title="Buscar en la conversación"
      subtitle={`Mensajes con ${conversation.name}`}
      closeLabel="Cerrar búsqueda en la conversación"
      testIDPrefix="dm-search"
      searchMessages={onSearchMessages}
      authorOptions={authorOptions}
      resultLocation={() => ({icon: 'message', label: conversation.name})}
      onSelectResult={onSelectResult}
      onClose={onClose}
      currentUserColor={currentUserColor}
      currentUserName={currentUserName}
      currentUserInitials={currentUserInitials}
      currentUserPhoto={currentUserPhoto}
    />
  );
}
