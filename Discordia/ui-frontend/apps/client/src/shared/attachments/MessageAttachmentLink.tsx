import type {MessageAttachment} from '@discordia/contracts';
import {
  colors,
  Icon,
  minTouchTarget,
  radii,
  spacing,
  Text,
} from '@discordia/design-system';
import {useEffect, useRef, useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

export type DownloadAttachment = (
  uploadId: string,
  signal: AbortSignal,
) => Promise<void>;

export function MessageAttachmentLink({
  attachment,
  onDownload,
}: {
  attachment: MessageAttachment;
  onDownload?: DownloadAttachment;
}) {
  const name = attachment.filename?.trim() || 'Archivo adjunto';
  const inFlight = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);

  useEffect(() => () => inFlight.current?.abort(), []);

  async function download() {
    if (!onDownload || inFlight.current) return;
    const controller = new AbortController();
    inFlight.current = controller;
    setBusy(true);
    try {
      await onDownload(attachment.uploadId, controller.signal);
    } finally {
      inFlight.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  if (!onDownload) {
    return (
      <View style={styles.link}>
        <Icon name="document" color={colors.textMuted} width={20} height={20} />
        <Text numberOfLines={1} style={styles.name}>
          {name}
        </Text>
      </View>
    );
  }

  return (
    <Pressable
      accessibilityRole="link"
      accessibilityLabel={'Descargar ' + name}
      accessibilityHint={
        attachment.status === 'pending'
          ? 'El archivo puede seguir pendiente'
          : undefined
      }
      accessibilityState={{busy, disabled: busy}}
      disabled={busy}
      onHoverIn={() => setHovered(true)}
      onHoverOut={() => setHovered(false)}
      onFocus={() => setFocused(true)}
      onBlur={() => setFocused(false)}
      onPress={event => {
        event.stopPropagation();
        void download();
      }}
      style={({pressed}) => [
        styles.link,
        hovered && styles.hovered,
        focused && styles.focused,
        pressed && styles.pressed,
      ]}>
      <Icon name="document" color={colors.textMuted} width={20} height={20} />
      <Text
        numberOfLines={1}
        style={[
          styles.name,
          styles.linkText,
          (hovered || focused) && styles.activeText,
        ]}>
        {name}
      </Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  link: {
    alignSelf: 'flex-start',
    maxWidth: '100%',
    minHeight: minTouchTarget,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    borderWidth: 1,
    borderColor: 'transparent',
    borderRadius: radii.sm,
  },
  hovered: {backgroundColor: colors.iconButtonHover},
  focused: {borderColor: colors.accent},
  pressed: {backgroundColor: colors.iconButtonPress},
  name: {flexShrink: 1, minWidth: 0},
  linkText: {color: colors.accent, textDecorationLine: 'underline'},
  activeText: {color: colors.textPrimary},
});
