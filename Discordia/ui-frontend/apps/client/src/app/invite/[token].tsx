import {useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpJoinServerRepository} from '../../features/joinServer/data/HttpJoinServerRepository';
import {JoinServerScreen} from '../../features/joinServer/view/JoinServerScreen';

export default function JoinServerRoute() {
  const router = useRouter();
  const {apiClient, status} = useAuth();
  const {token} = useLocalSearchParams<{token?: string}>();
  const repository = useMemo(
    () => new HttpJoinServerRepository(apiClient),
    [apiClient],
  );

  if (typeof token !== 'string') {
    return null;
  }

  return (
    <JoinServerScreen
      token={token}
      isAuthenticated={status === 'authenticated'}
      repository={repository}
      onJoined={serverId =>
        router.replace({
          pathname: '/home',
          params: {selectServerId: serverId, refreshToken: String(Date.now())},
        })
      }
      onLogin={() =>
        router.push({pathname: '/login', params: {next: `/invite/${token}`}})
      }
      onDismiss={() => router.replace('/')}
    />
  );
}
