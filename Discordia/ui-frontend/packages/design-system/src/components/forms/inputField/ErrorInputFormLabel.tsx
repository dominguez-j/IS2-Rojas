import {StyleSheet, View} from 'react-native';

import {Text} from '../../Text';
import {colors, spacing} from '../../../tokens';

export type ErrorInputFieldLabelProps = {
  error: string;
};

export function ErrorInputFieldLabel({error}: ErrorInputFieldLabelProps) {
  return (
    <View
      style={styles.messageRow}
      accessibilityRole="alert"
      accessibilityLiveRegion="polite">
      <Text style={styles.errorMarker}>!</Text>
      <Text variant="error" style={styles.messageText}>
        {error}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  messageRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: spacing.sm,
  },
  errorMarker: {
    color: colors.danger,
    fontSize: 12,
    fontWeight: '700',
    lineHeight: 16,
  },
  messageText: {
    flexShrink: 1,
    lineHeight: 16,
  },
});
