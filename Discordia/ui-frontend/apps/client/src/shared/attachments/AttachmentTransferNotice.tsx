import {colors, radii, spacing, Text} from '@discordia/design-system';
import {Pressable, StyleSheet, View} from 'react-native';

import type {AttachmentTransferControls} from './useAttachmentTransfers';

export function AttachmentTransferNotice({
  progress,
  showFilename,
}: {
  progress: NonNullable<AttachmentTransferControls['progress']>;
  showFilename: boolean;
}) {
  return (
    <View style={styles.card}>
      <View
        accessibilityLiveRegion="polite"
        accessibilityState={{busy: progress.busy}}>
        {showFilename ? (
          <Text numberOfLines={1}>{progress.filename}</Text>
        ) : null}
        <Text variant="hint">{progress.message}</Text>
      </View>
      {progress.action || progress.dismiss ? (
        <View style={styles.actions}>
          {[progress.action, progress.dismiss].flatMap(action =>
            action
              ? [
                  <Pressable
                    key={action.label}
                    accessibilityRole="button"
                    onPress={action.run}
                    style={styles.action}>
                    <Text variant="hint">{action.label}</Text>
                  </Pressable>,
                ]
              : [],
          )}
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.card,
    borderRadius: radii.sm,
    gap: spacing.xs,
    marginHorizontal: spacing.md,
    padding: spacing.sm,
  },
  actions: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  action: {
    minHeight: 44,
    justifyContent: 'center',
    paddingHorizontal: spacing.sm,
    backgroundColor: colors.iconButtonHover,
    borderRadius: radii.sm,
  },
});
