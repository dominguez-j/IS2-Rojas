import {View} from 'react-native';

import {Icon, colors} from '@discordia/design-system';

/** Marca al propietario del servidor en las listas de miembros. */
export function OwnerBadge({testID}: {testID?: string}) {
  return (
    <View
      accessible
      accessibilityLabel="Propietario del servidor"
      testID={testID}>
      <Icon name="owner" color={colors.warning} width={14} height={14} />
    </View>
  );
}
