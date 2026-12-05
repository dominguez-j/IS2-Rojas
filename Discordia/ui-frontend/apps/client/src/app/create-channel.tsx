import {useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpCreateChannelRepository} from '../features/createChannel/data/HttpCreateChannelRepository';
import {CreateChannelScreen} from '../features/createChannel/view/CreateChannelScreen';

export default function CreateChannelRoute() {
  const router = useRouter();
  const {apiClient} = useAuth();
  const {serverId, type, categoryId} = useLocalSearchParams<{
    serverId?: string;
    type?: string;
    categoryId?: string;
  }>();
  const repository = useMemo(
    () => new HttpCreateChannelRepository(apiClient),
    [apiClient],
  );

  if (typeof serverId !== 'string') {
    return null;
  }

  const initialType = type === 'VOICE' ? 'VOICE' : 'TEXT';

  return (
    <CreateChannelScreen
      serverId={serverId}
      repository={repository}
      initialType={initialType}
      categoryId={typeof categoryId === 'string' ? categoryId : undefined}
      onCreated={() =>
        router.dismissTo({
          pathname: '/home',
          params: {selectServerId: serverId, refreshToken: String(Date.now())},
        })
      }
      onCancel={() => router.back()}
    />
  );
}
