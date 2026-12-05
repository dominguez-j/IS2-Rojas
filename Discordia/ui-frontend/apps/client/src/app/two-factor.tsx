import {Redirect, useLocalSearchParams, useRouter} from 'expo-router';
import {useCallback, useMemo, useState} from 'react';

import {useAuth} from '@discordia/auth';
import {
  useAccountAuthentication,
  type AccountAuthParams,
} from '../features/accounts/viewmodel/useAccountAuthentication';

import {afterLoginPath} from '../features/login/model/afterLoginPath';
import {HttpTwoFactorLoginRepository} from '../features/twoFactor/data/HttpTwoFactorLoginRepository';
import {TwoFactorLoginScreen} from '../features/twoFactor/view/TwoFactorLoginScreen';

export default function TwoFactorRoute() {
  const router = useRouter();
  const {next, ...query} = useLocalSearchParams<
    AccountAuthParams & {next?: string}
  >();
  const {allowed, managed, params, expectedUsername} =
    useAccountAuthentication(query);
  const {
    verifyTwoFactor,
    cancelTwoFactor,
    twoFactorPending,
    deviceAccounts,
    status,
  } = useAuth();
  // Se mira solo al entrar: si el desafío vence estando acá, la pantalla
  // muestra el motivo antes de volver al login en vez de redirigir de golpe.
  const [arrivedWithPendingLogin] = useState(twoFactorPending);
  const repository = useMemo(
    () => new HttpTwoFactorLoginRepository(verifyTwoFactor, cancelTwoFactor),
    [verifyTwoFactor, cancelTwoFactor],
  );
  const backToLogin = useCallback(
    () =>
      router.replace({
        pathname: '/login',
        params: managed
          ? {
              account: expectedUsername,
              addAccount: expectedUsername ? undefined : '1',
            }
          : next
            ? {next}
            : {},
      }),
    [expectedUsername, managed, next, router],
  );

  // Sin login pendiente (p. ej. se recargó la página) no hay código que pedir.
  if (!allowed)
    return (
      <Redirect
        href={
          deviceAccounts
            ? '/accounts'
            : status === 'authenticated'
              ? '/home'
              : '/login'
        }
      />
    );
  if (!arrivedWithPendingLogin) {
    return <Redirect href={{pathname: '/login', params}} />;
  }

  return (
    <TwoFactorLoginScreen
      repository={repository}
      onLoggedIn={() =>
        router.replace(managed ? '/home' : afterLoginPath(next))
      }
      onBackToLogin={backToLogin}
    />
  );
}
