import {useRouter, useLocalSearchParams} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpRecoverPasswordRepository} from '../features/recoverPassword/data/HttpRecoverPasswordRepository';
import {RecoverPasswordScreen} from '../features/recoverPassword/view/RecoverPasswordScreen';

export default function RecoverPasswordRoute() {
  const router = useRouter();
  const {token} = useLocalSearchParams<{token: string}>();
  const {recoverPassword} = useAuth();
  const repository = useMemo(
    () => new HttpRecoverPasswordRepository(recoverPassword),
    [recoverPassword],
  );

  return (
    <RecoverPasswordScreen
      repository={repository}
      token={token}
      onSuccess={() => router.replace('/login')}
      onLoginPress={() => router.replace('/login')}
    />
  );
}
