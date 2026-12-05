import {useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {copyToClipboard} from '../features/inviteServer/data/clipboard';
import {HttpTwoFactorSettingsRepository} from '../features/twoFactor/data/HttpTwoFactorSettingsRepository';
import {TwoFactorSettingsScreen} from '../features/twoFactor/view/TwoFactorSettingsScreen';

export default function TwoFactorSettingsRoute() {
  const router = useRouter();
  const {apiClient} = useAuth();
  const repository = useMemo(
    () => new HttpTwoFactorSettingsRepository(apiClient),
    [apiClient],
  );
  const close = () =>
    router.canGoBack() ? router.back() : router.replace('/home');

  return (
    <TwoFactorSettingsScreen
      repository={repository}
      copyToClipboard={copyToClipboard}
      onClose={close}
    />
  );
}
