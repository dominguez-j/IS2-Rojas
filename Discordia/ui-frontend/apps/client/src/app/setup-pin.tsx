import {useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpPinSetupRepository} from '../features/devicePin/data/HttpPinSetupRepository';
import {PinSetupScreen} from '../features/devicePin/view/PinSetupScreen';

export default function SetupPinRoute() {
  const router = useRouter();
  const {configureDevicePin} = useAuth();
  const repository = useMemo(
    () => new HttpPinSetupRepository(configureDevicePin),
    [configureDevicePin],
  );
  const close = () =>
    router.canGoBack() ? router.back() : router.replace('/home');

  return (
    <PinSetupScreen
      repository={repository}
      onConfigured={close}
      onCancel={close}
    />
  );
}
