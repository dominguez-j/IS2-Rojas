import {StyleSheet, View} from 'react-native';

import {Avatar, Icon, Text, colors, spacing} from '@discordia/design-system';

import {useLiveSpeaking} from '../viewmodel/useLiveSpeaking';
import {useVoiceParticipantAvatars} from '../viewmodel/useVoiceParticipantAvatars';
import type {VoiceParticipant} from '../model/VoiceModel';

/** Quién está conectado a un canal de voz, debajo de su fila en la barra de canales. */
export function VoiceChannelParticipants({
  channelId,
  participants,
}: {
  channelId: string;
  participants: VoiceParticipant[];
}) {
  const connected = useVoiceParticipantAvatars(
    useLiveSpeaking(channelId, participants),
  );
  if (connected.length === 0) return null;

  return (
    <View style={styles.list} accessibilityLabel="Participantes conectados">
      {connected.map(participant => (
        <View
          key={participant.username}
          style={styles.row}
          accessible
          accessibilityLabel={[
            participant.displayName,
            ...statusOf(participant),
          ].join(', ')}>
          <View
            style={[
              styles.avatarRing,
              participant.speaking ? styles.avatarRingSpeaking : null,
            ]}
            testID={
              participant.speaking
                ? 'voice-sidebar-speaking-' + participant.username
                : undefined
            }>
            <Avatar
              label={participant.displayName.slice(0, 1).toUpperCase()}
              color={participant.avatarColor}
              uri={participant.avatarUri}
              crop={participant.avatarCrop}
              size={24}
              testID={'voice-sidebar-avatar-' + participant.username}
            />
          </View>
          <Text variant="muted" style={styles.name} numberOfLines={1}>
            {participant.displayName}
          </Text>
          {participant.screenSharing ? (
            <Icon
              name="screenShare"
              color={colors.success}
              width={14}
              height={14}
            />
          ) : null}
          {participant.camera ? (
            <Icon
              name="camera"
              color={colors.textMuted}
              width={14}
              height={14}
            />
          ) : null}
          {/* Ensordecido implica no hablar: reemplaza al micrófono silenciado. */}
          {participant.deafened ? (
            <Icon
              name="headphonesOff"
              color={colors.textMuted}
              width={14}
              height={14}
            />
          ) : participant.muted ? (
            <Icon
              name="microphoneOff"
              color={colors.textMuted}
              width={14}
              height={14}
            />
          ) : null}
        </View>
      ))}
    </View>
  );
}

function statusOf(participant: VoiceParticipant): string[] {
  return [
    participant.screenSharing ? 'compartiendo pantalla' : null,
    participant.camera ? 'con cámara' : null,
    participant.deafened
      ? 'ensordecido'
      : participant.muted
        ? 'micrófono silenciado'
        : null,
  ].filter((status): status is string => status !== null);
}

const styles = StyleSheet.create({
  list: {
    gap: spacing.sm,
    paddingLeft: spacing.xl,
    paddingRight: spacing.sm,
    paddingVertical: spacing.xs,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  name: {
    flex: 1,
  },
  // El anillo siempre ocupa lugar, así el nombre no se mueve al hablar.
  avatarRing: {
    padding: 1,
    borderRadius: 14,
    borderWidth: 2,
    borderColor: 'transparent',
  },
  avatarRingSpeaking: {
    borderColor: colors.success,
  },
});
