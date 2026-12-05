import {useRouter} from 'expo-router';
import {Linking} from 'react-native';
import {useAuth} from '@discordia/auth';

import {WelcomeScreen} from '../features/welcome/view/WelcomeScreen';

export default function WelcomeRoute() {
  const router = useRouter();
  const {deviceAccounts} = useAuth();

  return (
    <WelcomeScreen
      onLoginPress={() =>
        router.push(
          deviceAccounts?.availability !== 'unavailable' &&
            deviceAccounts?.accounts.length
            ? '/accounts'
            : '/login',
        )
      }
      onRegisterPress={() => router.push('/register')}
      onOpenLink={url => void Linking.openURL(url)}
    />
  );
}
