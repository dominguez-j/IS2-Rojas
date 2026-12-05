import {serverChannelsCache} from '../shared/cache/defaultServerChannelsCache';
import {serverMembersCache} from '../shared/cache/defaultServerMembersCache';
import {useLocalSearchParams, useRouter} from 'expo-router';
import {useCallback, useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpRoleRepository} from '../features/roles/data/HttpRoleRepository';
import {HttpChannelRepository} from '../features/server/data/HttpChannelRepository';
import {HttpMessageRepository} from '../features/server/data/HttpMessageRepository';
import {HttpServerRepository} from '../features/server/data/HttpServerRepository';
import {useMessagingSocket} from '../shared/realtime/RealtimeProvider';
import {MockMessageRepository} from '../features/server/data/MockMessageRepository';
import {ChannelSettingsScreen} from '../features/server/view/ChannelSettingsScreen';
import {usePublicProfiles} from '../shared/profile/ProfileProvider';

/** Composition root de los ajustes de canal. */
export default function ChannelSettingsRoute() {
  const router = useRouter();
  const {apiClient, username} = useAuth();
  const publicProfiles = usePublicProfiles();
  const {channelId, serverId} = useLocalSearchParams<{
    channelId?: string;
    serverId?: string;
  }>();
  const channelRepository = useMemo(
    () => new HttpChannelRepository(apiClient),
    [apiClient],
  );
  const messagingSocket = useMessagingSocket();
  const serverRepository = useMemo(
    () =>
      new HttpServerRepository(
        apiClient,
        new HttpMessageRepository(
          apiClient,
          messagingSocket,
          new MockMessageRepository(),
          username,
        ),
        username,
        publicProfiles,
        username ? serverMembersCache.forAccount(username) : null,
        username ? serverChannelsCache.forAccount(username) : null,
      ),
    [apiClient, messagingSocket, username, publicProfiles],
  );
  const roleRepository = useMemo(
    () => new HttpRoleRepository(apiClient),
    [apiClient],
  );
  // Después de borrar el canal se vuelve al mismo servidor (no al inicio). El refresco saca el
  // canal de la barra y la selección pasa al primero que quede.
  const handleDeleted = useCallback(() => {
    if (typeof serverId !== 'string') return;
    router.dismissTo({
      pathname: '/home',
      params: {selectServerId: serverId, refreshToken: String(Date.now())},
    });
  }, [router, serverId]);

  if (typeof channelId !== 'string' || typeof serverId !== 'string')
    return null;

  return (
    <ChannelSettingsScreen
      channelId={channelId}
      serverId={serverId}
      channelRepository={channelRepository}
      serverRepository={serverRepository}
      roleRepository={roleRepository}
      onDeleted={handleDeleted}
      currentUsername={username}
    />
  );
}
