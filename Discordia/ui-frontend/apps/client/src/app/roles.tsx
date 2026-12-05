import {useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';
import {StyleSheet, View} from 'react-native';

import {useAuth} from '@discordia/auth';
import {Text} from '@discordia/design-system';

import {HttpRoleRepository} from '../features/roles/data/HttpRoleRepository';
import {RolesScreen} from '../features/roles/view/RolesScreen';
import {BackButton} from '../shared/components/BackButton';
import {PanelHeader} from '../shared/components/PanelHeader';

/**
 * Ruta de administración de roles locales del servidor. Es el composition root:
 * construye el repository real y se lo pasa a la pantalla.
 */
export default function RolesRoute() {
  const router = useRouter();
  const {apiClient} = useAuth();
  const {serverId} = useLocalSearchParams<{serverId?: string}>();
  const repository = useMemo(
    () => new HttpRoleRepository(apiClient),
    [apiClient],
  );

  if (typeof serverId !== 'string') {
    return null;
  }

  return (
    <View style={styles.screen} testID="roles-route">
      <PanelHeader>
        <BackButton
          onPress={() =>
            router.canGoBack() ? router.back() : router.replace('/home')
          }
          accessibilityLabel="Volver"
        />
        <Text variant="body" style={styles.headerText}>
          Roles del servidor
        </Text>
      </PanelHeader>
      <RolesScreen serverId={serverId} repository={repository} />
    </View>
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
  },
  headerText: {
    fontWeight: '700',
  },
});
