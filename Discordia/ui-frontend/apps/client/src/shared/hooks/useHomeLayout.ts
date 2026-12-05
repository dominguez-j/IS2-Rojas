import {useState} from 'react';

import {useIsCompactLayout} from '../layout/useIsCompactLayout';

export type CompactPane = 'list' | 'content' | 'members' | 'direct-message';

export function useHomeLayout() {
  const isCompact = useIsCompactLayout();
  const [compactPane, setCompactPane] = useState<CompactPane>('list');
  const [selectedMemberId, setSelectedMemberId] = useState<string | null>(null);

  const handleSelectHome = (selectHome: () => void) => {
    selectHome();
    setCompactPane('list');
  };

  const handleSelectServer = (
    selectServer: (serverId: string) => void,
    serverId: string,
  ) => {
    selectServer(serverId);
    setCompactPane('list');
  };

  const handleSelectChannel = (
    selectChannel: (channelId: string) => void,
    channelId: string,
  ) => {
    selectChannel(channelId);
    setCompactPane('content');
  };

  const handleBackToList = () => setCompactPane('list');

  const handleSelectConversation = (
    setActiveConversationId: (id: string) => void,
    conversationId: string,
  ) => {
    setActiveConversationId(conversationId);
    if (isCompact) setCompactPane('direct-message');
  };

  const handleOpenFriends = (
    setActiveConversationId: (id: string | null) => void,
  ) => {
    setActiveConversationId(null);
    setCompactPane('content');
  };

  return {
    isCompact,
    compactPane,
    setCompactPane,
    selectedMemberId,
    setSelectedMemberId,
    handleSelectHome,
    handleSelectServer,
    handleSelectChannel,
    handleBackToList,
    handleSelectConversation,
    handleOpenFriends,
  };
}
