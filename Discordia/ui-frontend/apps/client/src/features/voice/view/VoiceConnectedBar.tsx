import {Pressable, StyleSheet, View} from 'react-native';

import {
  Icon,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import {usePrivateCalls} from '../viewmodel/usePrivateCalls';
import {useVoiceSession} from '../viewmodel/useVoiceSession';

/**
 * Franja sobre la barra de usuario mientras hay una llamada de voz: la llamada
 * sigue aunque se navegue a otro canal, servidor o conversación, así que desde
 * acá se vuelve a la sala o se cuelga. Una llamada privada 1:1 vuelve a su
 * conversación; un canal de voz, a su canal.
 */
export function VoiceConnectedBar({
  onOpenChannel,
  onOpenConversation,
}: {
  onOpenChannel?: (serverId: string, channelId: string) => void;
  /** Vuelve a la conversación de una llamada privada 1:1. */
  onOpenConversation?: (conversationId: string) => void;
}) {
  const session = useVoiceSession();
  const {phase} = usePrivateCalls();
  const room = session.room;
  if (!room || session.status === 'idle') return null;

  const call = room.call;
  const connected = session.status === 'connected';
  // Una llamada saliente ya conectada a la sala no está "conectada" hasta que la contestan.
  const ringing = call !== undefined && phase === 'outgoing';
  const place = room.serverName
    ? `${room.channelName} / ${room.serverName}`
    : room.channelName;

  const status = ringing
    ? 'Llamando…'
    : connected
      ? call
        ? 'Llamada conectada'
        : 'Voz conectada'
      : 'Conectando…';
  const statusStyle =
    ringing || !connected ? styles.statusConnecting : styles.statusConnected;

  const canOpen = call ? !!onOpenConversation : !!onOpenChannel;
  const openConnected = () => {
    if (call) onOpenConversation?.(call.conversationId);
    else onOpenChannel?.(room.serverId, room.channelId);
  };

  return (
    <View style={styles.bar} testID="voice-connected-bar">
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={
          call
            ? `Volver a la llamada con ${room.channelName}`
            : `Volver al canal de voz ${room.channelName}`
        }
        disabled={!canOpen}
        onPress={openConnected}
        style={({pressed}) => [
          styles.info,
          pressed ? styles.infoPressed : null,
        ]}>
        <Text variant="label" style={[styles.status, statusStyle]}>
          {status}
        </Text>
        <Text variant="hint" numberOfLines={1}>
          {place}
        </Text>
      </Pressable>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={call ? 'Colgar llamada' : 'Desconectarse de la voz'}
        onPress={() => void session.leave()}
        style={({pressed}) => [
          styles.hangUp,
          pressed ? styles.infoPressed : null,
        ]}>
        <Icon name="call" color={colors.danger} width={20} height={20} />
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  bar: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.divider,
  },
  info: {
    flex: 1,
    minWidth: 0,
    paddingHorizontal: spacing.xs,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
  },
  infoPressed: {
    backgroundColor: colors.iconButtonHover,
  },
  status: {
    fontWeight: '700',
  },
  statusConnected: {
    color: colors.success,
  },
  statusConnecting: {
    color: colors.textMuted,
  },
  hangUp: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
});
