import {StyleSheet, View} from 'react-native';

import {FormModal, Text, colors, spacing} from '@discordia/design-system';

import type {Channel} from '../model/ServerModel';
import {ChannelIcon} from '../../../shared/components/ChannelIcon';

export function ChannelInfoModal({
  channel,
  onClose,
}: {
  channel: Channel | null;
  onClose: () => void;
}) {
  if (!channel) {
    return null;
  }

  return (
    <FormModal
      closeLabel="Cerrar tema del canal"
      onClose={onClose}
      testID="channel-info-modal">
      <View style={styles.content}>
        <View style={styles.header}>
          <ChannelIcon
            kind={channel.kind}
            color={colors.textPrimary}
            size={28}
          />
          <Text variant="title" style={styles.title}>
            {channel.name}
          </Text>
        </View>
        {channel.topic ? (
          <Text variant="body" style={styles.topic}>
            {channel.topic}
          </Text>
        ) : (
          <Text variant="muted" style={styles.topic}>
            Este canal no tiene tema.
          </Text>
        )}
      </View>
    </FormModal>
  );
}

const styles = StyleSheet.create({
  content: {
    gap: spacing.md,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  title: {
    flex: 1,
  },
  topic: {
    lineHeight: 22,
  },
});
