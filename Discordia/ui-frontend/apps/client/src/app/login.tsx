import {Redirect, useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';
import {useAccountAuthentication} from '../features/accounts/viewmodel/useAccountAuthentication';

import {useAuth} from '@discordia/auth';

import {HttpGoogleLoginRepository} from '../features/login/data/HttpGoogleLoginRepository';
import {HttpLoginRepository} from '../features/login/data/HttpLoginRepository';
import {useGoogleIdToken} from '../features/login/data/useGoogleIdToken';
import {afterLoginPath} from '../features/login/model/afterLoginPath';
import {LoginScreen} from '../features/login/view/LoginScreen';

export default function LoginRoute() {
  const router = useRouter();
  const {registered, passwordResetRequested, next, account, addAccount} =
    useLocalSearchParams<{
      registered?: string;
      passwordResetRequested?: string;
      next?: string;
      account?: string;
      addAccount?: string;
    }>();
  const {signIn, signInWithGoogle, hasDevicePin, status, deviceAccounts} =
    useAuth();
  const {
    allowed,
    managed,
    expectedUsername,
    params,
    requireFocus,
    handoff,
    cancel,
  } = useAccountAuthentication({account, addAccount});
  const repository = useMemo(
    () =>
      new HttpLoginRepository((identifier, password) => {
        requireFocus();
        return expectedUsername
          ? signIn(identifier, password, expectedUsername)
          : signIn(identifier, password);
      }),
    [expectedUsername, requireFocus, signIn],
  );
  const googleProvider = useGoogleIdToken();
  const googleRepository = useMemo(
    () =>
      new HttpGoogleLoginRepository(idToken => {
        requireFocus();
        return expectedUsername
          ? signInWithGoogle(idToken, expectedUsername)
          : signInWithGoogle(idToken);
      }),
    [expectedUsername, requireFocus, signInWithGoogle],
  );

  if (!allowed)
    return (
      <Redirect
        href={
          account || addAccount
            ? deviceAccounts
              ? '/accounts'
              : status === 'authenticated'
                ? '/home'
                : '/welcome'
            : afterLoginPath(next)
        }
      />
    );

  return (
    <LoginScreen
      repository={repository}
      google={{provider: googleProvider, repository: googleRepository}}
      onLoggedIn={() =>
        router.replace(managed ? '/home' : afterLoginPath(next))
      }
      accountLabel={expectedUsername}
      onCancel={
        managed
          ? () => {
              cancel();
              router.replace('/accounts');
            }
          : undefined
      }
      onTwoFactorRequired={() => {
        handoff();
        router.replace({
          pathname: '/two-factor',
          params: managed ? params : next ? {next} : {},
        });
      }}
      registrationSuccess={registered === '1'}
      passwordResetRequested={passwordResetRequested === '1'}
      onRegistrationSuccessDismiss={() =>
        router.setParams({registered: undefined})
      }
      onPasswordResetRequestedDismiss={() =>
        router.setParams({passwordResetRequested: undefined})
      }
      onRegisterPress={managed ? undefined : () => router.replace('/register')}
      onForgotPasswordPress={
        managed ? undefined : () => router.replace('/forgot-password')
      }
      brandAccessibilityLabel={
        status === 'authenticated' ? 'Ir al inicio' : undefined
      }
      onBrandPress={() => {
        if (managed) cancel();
        router.dismissTo(status === 'authenticated' ? '/home' : '/welcome');
      }}
      onPinLoginPress={
        hasDevicePin
          ? () => router.replace({pathname: '/pin-login', params})
          : undefined
      }
    />
  );
}
