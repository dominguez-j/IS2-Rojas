import {serverListCache} from '../shared/cache/defaultServerListCache';
import {requestAttachmentDownload} from '../shared/attachments/data/requestAttachmentDownload';
import {ServerCacheInvalidator} from '../shared/cache/ServerCacheInvalidator';
import {serverChannelsCache} from '../shared/cache/defaultServerChannelsCache';
import {channelMessagesCache} from '../shared/cache/defaultChannelMessagesCache';
import {serverMembersCache} from '../shared/cache/defaultServerMembersCache';
import {useLocalSearchParams, useRouter} from 'expo-router';
import {useCallback, useMemo, useState} from 'react';

import {useAuth} from '@discordia/auth';
import {isPushMutesEnabled} from '@discordia/config';

import {HttpPushMuteRepository} from '../features/push/data/HttpPushMuteRepository';
import {PushMuteProvider} from '../features/push/view/PushMuteProvider';

import {HttpMessageRepository} from '../features/server/data/HttpMessageRepository';
import {HttpReadStateRepository} from '../features/server/data/HttpReadStateRepository';
import {HttpServerRepository} from '../features/server/data/HttpServerRepository';
import {useRealtimeSession} from '../shared/realtime/RealtimeProvider';
import {MockMessageRepository} from '../features/server/data/MockMessageRepository';
import {HttpRoleRepository} from '../features/roles/data/HttpRoleRepository';
import {HomeScreen} from '../features/home/view/HomeScreen';
import type {HomeLocation} from '../features/home/model/HomeModel';
import {HttpDirectMessageRepository} from '../features/home/data/HttpDirectMessageRepository';
import {HttpOwnershipTransferRepository} from '../features/transferOwnership/data/HttpOwnershipTransferRepository';
import {HttpVoiceRepository} from '../features/voice/data/HttpVoiceRepository';
import {
  realtimeCallSignals,
  realtimeParticipantSignals,
} from '../features/voice/data/RealtimeVoiceSignals';
import {HttpServerEmojiRepository} from '../features/serverEmojis/data/HttpServerEmojiRepository';
import {HttpServerIconRepository} from '../features/serverIcons/data/HttpServerIconRepository';
import {LiveKitVoiceConnection} from '../features/voice/data/LiveKitVoiceConnection';
import {VoiceProvider} from '../features/voice/view/VoiceProvider';
import {IncomingCallPushHandler} from '../features/voice/view/IncomingCallPushHandler';
import {usePublicProfiles} from '../shared/profile/ProfileProvider';

const createVoiceConnection = () => new LiveKitVoiceConnection();

export default function HomeRoute() {
  const {apiClient, username} = useAuth();
  const pushMutes = useMemo(
    () => (isPushMutesEnabled() ? new HttpPushMuteRepository(apiClient) : null),
    [apiClient],
  );
  const voiceRepository = useMemo(
    () => new HttpVoiceRepository(apiClient),
    [apiClient],
  );
  const {source} = useRealtimeSession();
  const callSignals = useMemo(() => realtimeCallSignals(source), [source]);
  const participantSignals = useMemo(
    () => realtimeParticipantSignals(source),
    [source],
  );

  return (
    <VoiceProvider
      key={username}
      repository={voiceRepository}
      createConnection={createVoiceConnection}
      callSignals={callSignals}
      participantSignals={participantSignals}>
      <IncomingCallPushHandler username={username} />
      <PushMuteProvider key={username} repository={pushMutes}>
        <HomeScreenRoute />
      </PushMuteProvider>
    </VoiceProvider>
  );
}

function HomeScreenRoute() {
  const router = useRouter();
  const {selectServerId, refreshToken, serverId, channelId, conversationId} =
    useLocalSearchParams<{
      selectServerId?: string;
      refreshToken?: string;
      serverId?: string;
      channelId?: string;
      conversationId?: string;
    }>();
  // Se lee una sola vez: después la URL sigue a la selección, no al revés.
  const [initialLocation] = useState<HomeLocation>(() => ({
    ...(typeof serverId === 'string' ? {serverId} : {}),
    ...(typeof channelId === 'string' ? {channelId} : {}),
    ...(typeof conversationId === 'string' ? {conversationId} : {}),
  }));
  const handleLocationChange = useCallback(
    (location: HomeLocation) => {
      // `selectServerId` y `refreshToken` son de un solo uso: si quedaran en la URL, un refresh
      // los volvería a aplicar por encima de la ubicación real.
      router.setParams({
        serverId: location.serverId,
        channelId: location.channelId,
        conversationId: location.conversationId,
        selectServerId: undefined,
        refreshToken: undefined,
      });
    },
    [router],
  );
  const {signOut, apiClient, username, devicePinSupported, deviceAccounts} =
    useAuth();
  const publicProfiles = usePublicProfiles();

  const {messagingSocket, serverInterest} = useRealtimeSession();

  const serversCache = useMemo(() => {
    if (!username) return null;
    const invalidator = new ServerCacheInvalidator(
      serverMembersCache.forAccount(username),
      serverChannelsCache.forAccount(username),
      channelMessagesCache.forAccount(username),
    );
    return serverListCache.forAccount(username, ids =>
      invalidator.reconcile(ids),
    );
  }, [username]);

  const repository = useMemo(
    () =>
      new HttpServerRepository(
        apiClient,
        new HttpMessageRepository(
          apiClient,
          messagingSocket,
          new MockMessageRepository(),
          username,
          username ? channelMessagesCache.forAccount(username) : null,
        ),
        username,
        publicProfiles,
        username ? serverMembersCache.forAccount(username) : null,
        username ? serverChannelsCache.forAccount(username) : null,
        serversCache,
      ),
    [apiClient, messagingSocket, username, publicProfiles, serversCache],
  );

  const readStateRepository = useMemo(
    () => new HttpReadStateRepository(apiClient, messagingSocket),
    [apiClient, messagingSocket],
  );

  const roleRepository = useMemo(
    () => new HttpRoleRepository(apiClient),
    [apiClient],
  );

  const ownershipTransferRepository = useMemo(
    () => new HttpOwnershipTransferRepository(apiClient),
    [apiClient],
  );

  const emojiRepository = useMemo(
    () => new HttpServerEmojiRepository(apiClient),
    [apiClient],
  );

  const iconRepository = useMemo(
    () => new HttpServerIconRepository(apiClient),
    [apiClient],
  );

  const directMessageRepository = useMemo(
    () => new HttpDirectMessageRepository(apiClient, messagingSocket, username),
    [apiClient, messagingSocket, username],
  );

  const getAttachmentDownload = useCallback(
    (uploadId: string, signal: AbortSignal) =>
      requestAttachmentDownload(apiClient, uploadId, signal),
    [apiClient],
  );

  return (
    <HomeScreen
      repository={repository}
      serverInterest={serverInterest}
      roleRepository={roleRepository}
      directMessageRepository={directMessageRepository}
      attachmentSocket={messagingSocket}
      requestAttachmentDownload={getAttachmentDownload}
      ownershipTransferRepository={ownershipTransferRepository}
      readStateRepository={readStateRepository}
      emojiRepository={emojiRepository}
      iconRepository={iconRepository}
      selectServerId={selectServerId}
      refreshToken={refreshToken}
      initialLocation={initialLocation}
      onLocationChange={handleLocationChange}
      onLogout={() => {
        void signOut()
          .catch(() => undefined)
          .then(() => router.replace('/login'));
      }}
      onConfigurePin={
        devicePinSupported ? () => router.push('/setup-pin') : undefined
      }
      onOpenTwoFactorSettings={() => router.push('/two-factor-settings')}
      onOpenPoints={() => router.push('/points')}
      onOpenBlockedUsers={() => router.push('/blocked-users')}
      onOpenAccountSwitcher={
        deviceAccounts ? () => router.push('/accounts') : undefined
      }
      onCreateServer={() => router.push('/create-server')}
      onCreateChannel={(serverId, categoryId) =>
        router.push(
          categoryId
            ? `/create-channel?serverId=${serverId}&categoryId=${encodeURIComponent(categoryId)}`
            : `/create-channel?serverId=${serverId}`,
        )
      }
      onCreateCategory={serverId =>
        router.push(`/create-category?serverId=${serverId}`)
      }
      currentUsername={username}
      onOpenServerSettings={(serverId, tab) =>
        router.push({
          pathname: '/server-settings',
          params: {serverId, ...(tab ? {tab} : {})},
        })
      }
      onOpenChannelSettings={(serverId, channelId) =>
        router.push(
          `/channel-settings?channelId=${encodeURIComponent(channelId)}&serverId=${encodeURIComponent(serverId)}`,
        )
      }
      onInviteToServer={server =>
        router.push({
          pathname: '/invite-server',
          params: {serverId: server.id, serverName: server.name},
        })
      }
    />
  );
}
