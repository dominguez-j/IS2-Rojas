import {StyleSheet, View} from 'react-native';

import {Text, colors, spacing} from '@discordia/design-system';

import {BackButton} from '../../../shared/components/BackButton';
import {PanelHeader} from '../../../shared/components/PanelHeader';

export function ActivityPanel({onBack}: {onBack?: () => void}) {
  return (
    <View style={[styles.column, onBack ? styles.columnFull : null]}>
      {onBack ? (
        <PanelHeader>
          <BackButton onPress={onBack} accessibilityLabel="Volver a amigos" />
          <Text variant="body" style={styles.headerText}>
            Actividad reciente
          </Text>
        </PanelHeader>
      ) : null}
      <View style={styles.content}>
        {!onBack ? (
          <Text variant="body" style={styles.title}>
            Actividad reciente
          </Text>
        ) : null}
        <Text variant="muted" style={styles.emptyText}>
          No hay nada que mostrar por ahora.
        </Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  column: {
    width: 300,
    flexShrink: 0,
    backgroundColor: colors.card,
  },
  columnFull: {
    width: undefined,
    flex: 1,
  },
  content: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.lg,
    gap: spacing.xs,
  },
  headerText: {
    fontWeight: '700',
  },
  title: {
    fontWeight: '700',
  },
  emptyText: {
    textAlign: 'center',
  },
});
