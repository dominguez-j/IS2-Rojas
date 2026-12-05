import {Pressable, StyleSheet, View} from 'react-native';

import {colors, Icon, radii, spacing, Text} from '@discordia/design-system';

type AttachmentListProps = {
  filename: string | null;
  problems: readonly string[] | null;
  pickerError: string | null;
  readyToSend?: boolean;
  onRemove?: () => void;
};

export function AttachmentList({
  filename,
  problems,
  pickerError,
  readyToSend,
  onRemove,
}: AttachmentListProps) {
  if (filename === null && !pickerError) return null;

  return (
    <View style={styles.container}>
      {filename !== null ? (
        <View style={styles.attachment}>
          <Icon
            name="document"
            color={colors.textMuted}
            width={20}
            height={20}
          />
          <View style={styles.details} accessibilityLiveRegion="polite">
            <Text numberOfLines={1}>{filename || 'Archivo adjunto'}</Text>
            {problems === null ? (
              <Text variant="hint">Validando archivo…</Text>
            ) : problems.length ? (
              problems.map(problem => (
                <Text variant="error" key={problem}>
                  {problem}
                </Text>
              ))
            ) : readyToSend ? null : (
              <Text variant="hint">
                El envío de archivos aún no está disponible.
              </Text>
            )}
          </View>
          {onRemove ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Quitar archivo adjunto"
              onPress={onRemove}
              style={({pressed}) => [styles.remove, pressed && styles.pressed]}>
              <Icon
                name="close"
                color={colors.textMuted}
                width={20}
                height={20}
              />
            </Pressable>
          ) : null}
        </View>
      ) : null}
      {pickerError ? (
        <Text variant="error" accessibilityLiveRegion="polite">
          {pickerError}
        </Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    marginHorizontal: spacing.md,
    marginTop: spacing.sm,
    gap: spacing.xs,
  },
  attachment: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: colors.card,
  },
  details: {
    flex: 1,
    minWidth: 0,
    gap: spacing.xs,
  },
  remove: {
    width: 44,
    height: 44,
    justifyContent: 'center',
    alignItems: 'center',
    borderRadius: radii.sm,
  },
  pressed: {
    backgroundColor: colors.iconButtonPress,
  },
});
