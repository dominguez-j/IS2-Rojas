import React from 'react';
import {Pressable, StyleSheet, TouchableOpacity} from 'react-native';

import {Icon, Text, colors, spacing} from '@discordia/design-system';

import type {Channel} from '../model/ServerModel';
import {ChannelIcon} from '../../../shared/components/ChannelIcon';
import {BackButton} from '../../../shared/components/BackButton';
import {PanelHeader} from '../../../shared/components/PanelHeader';
import {ChannelInfoModal} from './ChannelInfoModal';

export function ChannelHeader({
  channel,
  onBack,
  onToggleMembers,
  onSearch,
  membersVisible = false,
}: {
  channel: Channel | null;
  onBack?: () => void;
  onToggleMembers?: () => void;
  onSearch?: () => void;
  membersVisible?: boolean;
}) {
  const [showInfoModal, setShowInfoModal] = React.useState(false);

  const handleTopicPress = () => {
    if (channel?.topic) {
      setShowInfoModal(true);
    }
  };

  return (
    <>
      <PanelHeader>
        {onBack ? (
          <BackButton
            onPress={onBack}
            accessibilityLabel="Volver a los canales"
          />
        ) : null}

        {channel ? (
          <>
            <ChannelIcon
              kind={channel.kind}
              color={colors.textPrimary}
              size={20}
            />
            <Text variant="body" style={styles.name} numberOfLines={1}>
              {channel.name}
            </Text>
            {channel.topic ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Ver tema del canal"
                onPress={handleTopicPress}
                style={styles.topicContainer}>
                <Text variant="muted"> | </Text>
                <Text variant="muted" numberOfLines={1} style={styles.topic}>
                  {channel.topic}
                </Text>
              </Pressable>
            ) : null}
          </>
        ) : null}

        {onSearch ? (
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel="Buscar mensajes"
            style={styles.headerButton}
            onPress={onSearch}>
            <Icon
              name="search"
              color={colors.textMuted}
              width={20}
              height={20}
            />
          </TouchableOpacity>
        ) : null}

        {onToggleMembers ? (
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel={
              membersVisible ? 'Ocultar miembros' : 'Mostrar miembros'
            }
            accessibilityState={{selected: membersVisible}}
            style={styles.membersButton}
            onPress={onToggleMembers}>
            <Icon
              name="groups"
              color={membersVisible ? colors.textPrimary : colors.textMuted}
              width={20}
              height={20}
            />
          </TouchableOpacity>
        ) : null}
      </PanelHeader>
      {showInfoModal && (
        <ChannelInfoModal
          channel={channel}
          onClose={() => setShowInfoModal(false)}
        />
      )}
    </>
  );
}

const styles = StyleSheet.create({
  icon: {
    marginRight: spacing.xs,
  },
  name: {
    fontWeight: '700',
    flexShrink: 1,
  },
  topic: {
    flex: 1,
    flexShrink: 1,
  },
  topicContainer: {
    flexDirection: 'row',
    alignItems: 'center',
    flex: 1,
    flexShrink: 1,
  },
  headerButton: {
    marginLeft: 'auto',
    paddingVertical: spacing.xs,
    paddingLeft: spacing.sm,
  },
  membersButton: {
    paddingVertical: spacing.xs,
    paddingLeft: spacing.sm,
  },
});
