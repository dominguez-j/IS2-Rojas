import {useRouter} from 'expo-router';

import {BlockedUsersScreen} from '../features/blocks/view/BlockedUsersScreen';

export default function BlockedUsersRoute() {
  const router = useRouter();
  const close = () =>
    router.canGoBack() ? router.back() : router.replace('/home');
  return <BlockedUsersScreen onClose={close} />;
}
