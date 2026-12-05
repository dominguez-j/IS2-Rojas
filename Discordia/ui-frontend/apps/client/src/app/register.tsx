import {useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpRegisterRepository} from '../features/register/data/HttpRegisterRepository';
import {RegisterScreen} from '../features/register/view/RegisterScreen';

export default function RegisterRoute() {
  const router = useRouter();
  const {signUp} = useAuth();
  const repository = useMemo(
    () => new HttpRegisterRepository(signUp),
    [signUp],
  );

  return (
    <RegisterScreen
      repository={repository}
      onRegistered={() =>
        router.replace({pathname: '/login', params: {registered: '1'}})
      }
      onLoginPress={() => router.replace('/login')}
      onBrandPress={() => router.dismissTo('/welcome')}
    />
  );
}
