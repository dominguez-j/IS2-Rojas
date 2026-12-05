import {Redirect, useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpPinLoginRepository} from '../features/devicePin/data/HttpPinLoginRepository';
import {PinLoginScreen} from '../features/devicePin/view/PinLoginScreen';
import {
  useAccountAuthentication,
  type AccountAuthParams,
} from '../features/accounts/viewmodel/useAccountAuthentication';

export default function PinLoginRoute() {
  const router = useRouter();
  const query = useLocalSearchParams<AccountAuthParams>();
  const {signInWithPin, status, deviceAccounts} = useAuth();
  const {allowed, expectedUsername, params, requireFocus} =
    useAccountAuthentication(query);
  const repository = useMemo(
    () =>
      new HttpPinLoginRepository(pin => {
        requireFocus();
        return expectedUsername
          ? signInWithPin(pin, expectedUsername)
          : signInWithPin(pin);
      }),
    [expectedUsername, requireFocus, signInWithPin],
  );
  const back = () => router.replace({pathname: '/login', params});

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

  return (
    <PinLoginScreen
      repository={repository}
      onLoggedIn={() => router.replace('/home')}
      onBlocked={back}
      onUsePasswordPress={back}
    />
  );
}
