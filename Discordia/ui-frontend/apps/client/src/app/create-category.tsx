import {useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpCreateCategoryRepository} from '../features/createCategory/data/HttpCreateCategoryRepository';
import {CreateCategoryScreen} from '../features/createCategory/view/CreateCategoryScreen';

export default function CreateCategoryRoute() {
  const router = useRouter();
  const {apiClient} = useAuth();
  const {serverId} = useLocalSearchParams<{serverId?: string}>();
  const repository = useMemo(
    () => new HttpCreateCategoryRepository(apiClient),
    [apiClient],
  );

  if (typeof serverId !== 'string') {
    return null;
  }

  return (
    <CreateCategoryScreen
      serverId={serverId}
      repository={repository}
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
