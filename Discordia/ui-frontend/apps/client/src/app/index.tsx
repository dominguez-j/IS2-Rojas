import {Redirect} from 'expo-router';

import {useAuth} from '@discordia/auth';

export default function IndexRoute() {
  const {status, sessionExpired, deviceAccounts} = useAuth();

  return (
    <Redirect
      href={
        status === 'authenticated'
          ? '/home'
          : deviceAccounts?.availability !== 'unavailable' &&
              deviceAccounts?.accounts.length
            ? '/accounts'
            : sessionExpired
              ? '/login'
              : '/welcome'
      }
    />
  );
}
