import {useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpForgotPasswordRepository} from '../features/forgotPassword/data/HttpForgotPasswordRepository';
import {ForgotPasswordScreen} from '../features/forgotPassword/view/ForgotPasswordScreen';

export default function ForgotPasswordRoute() {
  const router = useRouter();
  const {forgotPassword} = useAuth();
  const repository = useMemo(
    () => new HttpForgotPasswordRepository(forgotPassword),
    [forgotPassword],
  );

  return (
    <ForgotPasswordScreen
      repository={repository}
      onSuccess={() => router.replace('/login?passwordResetRequested=1')}
      onLoginPress={() => router.replace('/login')}
    />
  );
}
