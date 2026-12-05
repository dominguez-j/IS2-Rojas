import {useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpCreateServerRepository} from '../features/createServer/data/HttpCreateServerRepository';
import {CreateServerScreen} from '../features/createServer/view/CreateServerScreen';
import {HttpServerIconRepository} from '../features/serverIcons/data/HttpServerIconRepository';

export default function CreateServerRoute() {
  const router = useRouter();
  const {apiClient, username} = useAuth();
  const repository = useMemo(
    () => new HttpCreateServerRepository(apiClient),
    [apiClient],
  );
  const iconRepository = useMemo(
    () => new HttpServerIconRepository(apiClient),
    [apiClient],
  );

  return (
    <CreateServerScreen
      repository={repository}
      iconRepository={iconRepository}
      username={username}
      onCreated={() => router.replace('/home')}
      onCancel={() => router.replace('/home')}
    />
  );
}
