import {Redirect, useFocusEffect, useRouter} from 'expo-router';
import {useCallback} from 'react';
import {StyleSheet, View} from 'react-native';
import {useAuth} from '@discordia/auth';
import {AccountSwitcherScreen} from '../features/accounts/view/AccountSwitcherScreen';
import {useCachedOwnProfile} from '../shared/profile/ProfileProvider';

export default function AccountsRoute() {
  const router = useRouter();
  const {
    deviceAccounts,
    selectDeviceAccount,
    refreshDeviceAccounts,
    removeDeviceAccount,
    username,
    status,
    cancelTwoFactor,
  } = useAuth();
  const own = useCachedOwnProfile();
  useFocusEffect(
    useCallback(() => {
      void refreshDeviceAccounts?.().catch(() => undefined);
    }, [refreshDeviceAccounts]),
  );
  const close = useCallback(() => {
    cancelTwoFactor();
    if (router.canGoBack()) router.back();
    else router.replace(status === 'authenticated' ? '/home' : '/welcome');
  }, [cancelTwoFactor, router, status]);

  if (
    !deviceAccounts ||
    !selectDeviceAccount ||
    !refreshDeviceAccounts ||
    !removeDeviceAccount
  ) {
    return (
      <Redirect href={status === 'authenticated' ? '/home' : '/welcome'} />
    );
  }

  return (
    <View style={styles.container}>
      <AccountSwitcherScreen
        accounts={deviceAccounts.accounts}
        accountLimit={deviceAccounts.accountLimit}
        currentUsername={username}
        currentAlias={own?.alias}
        unavailable={deviceAccounts.availability === 'unavailable'}
        onSelect={async account => {
          const outcome = await selectDeviceAccount(account);
          if (outcome === 'reauth-required')
            router.replace({pathname: '/login', params: {account}});
          else router.replace('/home');
        }}
        onRemove={removeDeviceAccount}
        onReload={refreshDeviceAccounts}
        onAdd={() =>
          router.replace({pathname: '/login', params: {addAccount: '1'}})
        }
        onClose={close}
      />
    </View>
  );
}

const styles = StyleSheet.create({container: {flex: 1}});
