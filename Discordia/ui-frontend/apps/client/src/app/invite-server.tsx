import {useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {copyToClipboard} from '../features/inviteServer/data/clipboard';
import {HttpServerInvitationRepository} from '../features/inviteServer/data/HttpServerInvitationRepository';
import {buildInviteLink} from '../features/inviteServer/data/inviteLink';
import {InviteServerScreen} from '../features/inviteServer/view/InviteServerScreen';

export default function InviteServerRoute() {
  const router = useRouter();
  const {apiClient} = useAuth();
  const {serverId, serverName} = useLocalSearchParams<{
    serverId?: string;
    serverName?: string;
  }>();
  const repository = useMemo(
    () => new HttpServerInvitationRepository(apiClient),
    [apiClient],
  );

  if (typeof serverId !== 'string') {
    return null;
  }

  return (
    <InviteServerScreen
      serverId={serverId}
      serverName={typeof serverName === 'string' ? serverName : undefined}
      repository={repository}
      buildLink={buildInviteLink}
      copyToClipboard={copyToClipboard}
      onClose={() => router.back()}
    />
  );
}
