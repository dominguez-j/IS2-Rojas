import {Pressable, StyleSheet, View} from 'react-native';

import {
  Avatar,
  CustomScroll,
  Icon,
  PrimaryButton,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import {useVoiceParticipantAvatars} from '../../voice/viewmodel/useVoiceParticipantAvatars';
import {
  VoiceStage,
  layoutTiles,
  usePinnedTile,
  type LayoutTile,
} from '../../voice/view/VoiceStage';
import {useVoiceSession} from '../../voice/viewmodel/useVoiceSession';
import type {AvatarCrop} from '@discordia/contracts';
import type {Channel} from '../model/ServerModel';

export function VoiceChannelPanel({
  serverId,
  serverName,
  channel,
  userName,
  userInitials,
  userPhoto,
  userCrop,
  userColor = colors.accent,
  muted,
  deafened,
  blocked = false,
  blockedReason = 'No podés conectarte a la voz en este canal',
  onToggleMute,
  onToggleDeafen,
}: {
  serverId: string | null;
  serverName?: string;
  channel: Channel;
  userName: string;
  userInitials: string;
  userPhoto: string | null;
  userCrop?: AvatarCrop | null;
  userColor?: string;
  muted: boolean;
  deafened: boolean;
  /** Sin `connect` (p. ej. silencio temporal): el botón de entrar queda deshabilitado. */
  blocked?: boolean;
  /** Motivo del bloqueo (servidor vs canal), igual que el placeholder del composer. */
  blockedReason?: string;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
}) {
  const session = useVoiceSession();
  const inThisChannel = session.room?.channelId === channel.id;
  const joined = inThisChannel && session.status === 'connected';
  const connecting = inThisChannel && session.status === 'connecting';
  const participants = useVoiceParticipantAvatars(
    joined ? session.participants : [],
  );
  const error =
    session.error?.channelId === channel.id ? session.error.message : null;
  const connectedElsewhere = !!session.room && !inThisChannel;
  const tiles = layoutTiles(participants);
  const {pinned, togglePin, unpin} = usePinnedTile(tiles);
  const staged = joined && pinned !== null;

  const join = () => {
    if (!serverId) return;
    void session.join({
      serverId,
      serverName,
      channelId: channel.id,
      channelName: channel.name,
    });
  };

  const layout = (pinnedTile: LayoutTile | null) => (
    <VoiceStage
      tiles={tiles}
      pinned={pinnedTile}
      onTogglePin={togglePin}
      onUnpin={unpin}
      userName={userName}
      userInitials={userInitials}
      onToggleLocalMute={session.toggleParticipantMute}
      onToggleScreenAudio={session.toggleScreenAudioMute}
      onToggleOwnScreenAudio={() => void session.toggleOwnScreenAudio()}
    />
  );

  return (
    <View style={[styles.container, staged ? styles.containerStage : null]}>
      {/* Con algo fijado, el escenario usa todo el alto: el encabezado sobra. */}
      {staged ? null : (
        <>
          <Text variant="title">Canal de voz</Text>
          <Text variant="muted">
            {joined
              ? `Estás en ${channel.name}`
              : connectedElsewhere
                ? `Estás conectado a ${session.room?.channelName}. Al entrar acá salís de ese canal.`
                : `Entrá a ${channel.name} para hablar con el servidor.`}
          </Text>
        </>
      )}

      {joined ? (
        <View
          style={[styles.room, staged ? styles.roomStage : null]}
          testID="voice-room">
          {staged ? (
            layout(pinned)
          ) : (
            <>
              <Text variant="label" style={styles.participantHeading}>
                {`PARTICIPANTES — ${participants.length}`}
              </Text>
              <CustomScroll
                style={styles.participantScroll}
                contentContainerStyle={styles.participantScrollContent}
                testID="voice-participants-scroll">
                {layout(null)}
              </CustomScroll>
            </>
          )}
          <View style={styles.controls} testID="voice-controls">
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={
                muted ? 'Activar micrófono' : 'Silenciar micrófono'
              }
              accessibilityState={{selected: muted, disabled: deafened}}
              disabled={deafened}
              onPress={onToggleMute}
              style={[styles.control, muted ? styles.controlActive : null]}>
              <Icon
                name={muted ? 'microphoneOff' : 'microphone'}
                color={muted ? colors.danger : colors.textPrimary}
                width={20}
                height={20}
              />
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={
                deafened ? 'Dejar de ensordecer' : 'Ensordecer'
              }
              accessibilityState={{selected: deafened}}
              onPress={onToggleDeafen}
              style={[styles.control, deafened ? styles.controlActive : null]}>
              <Icon
                name={deafened ? 'headphonesOff' : 'headphones'}
                color={deafened ? colors.danger : colors.textPrimary}
                width={20}
                height={20}
              />
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={
                session.cameraOn ? 'Apagar cámara' : 'Prender cámara'
              }
              accessibilityState={{selected: session.cameraOn}}
              onPress={() => void session.toggleCamera()}
              style={[
                styles.control,
                session.cameraOn ? styles.controlOn : null,
              ]}>
              <Icon
                name={session.cameraOn ? 'camera' : 'cameraOff'}
                color={colors.textPrimary}
                width={20}
                height={20}
              />
            </Pressable>
            {session.screenShareAvailable ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={
                  session.screenSharing
                    ? 'Dejar de compartir pantalla'
                    : 'Compartir pantalla'
                }
                accessibilityState={{selected: session.screenSharing}}
                onPress={() => void session.toggleScreenShare()}
                style={[
                  styles.control,
                  session.screenSharing ? styles.controlOn : null,
                ]}>
                <Icon
                  name="screenShare"
                  color={colors.textPrimary}
                  width={20}
                  height={20}
                />
              </Pressable>
            ) : null}
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Salir del canal de voz"
              onPress={() => void session.leave()}
              style={[styles.control, styles.leaveControl]}>
              <Icon
                name="call"
                color={colors.textPrimary}
                width={20}
                height={20}
              />
            </Pressable>
          </View>
        </View>
      ) : (
        <View style={styles.joinCard}>
          <Avatar
            label={userInitials}
            color={userColor}
            uri={userPhoto}
            crop={userCrop}
            testID="voice-preview-avatar"
            size={88}
          />
          <Text variant="body" style={styles.participantName}>
            {userName}
          </Text>
          <View style={styles.joinButton}>
            <PrimaryButton
              title={`Entrar a ${channel.name}`}
              testID="join-voice-channel"
              disabled={!session.available || blocked}
              loading={connecting}
              onPress={join}
            />
          </View>
        </View>
      )}
      {error ? (
        <Text variant="hint" style={styles.error}>
          {error}
        </Text>
      ) : null}
      {blocked ? (
        <Text
          variant="hint"
          style={styles.notice}
          testID="voice-blocked-reason">
          {blockedReason}
        </Text>
      ) : !session.available ? (
        <Text variant="hint" style={styles.notice}>
          La conexión de audio todavía no está disponible.
        </Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    minHeight: 0,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
    padding: spacing.lg,
  },
  room: {
    flex: 1,
    minHeight: 0,
    width: '100%',
    maxWidth: 960,
    gap: spacing.md,
    padding: spacing.lg,
    backgroundColor: colors.card,
    borderRadius: radii.md,
  },
  participantHeading: {
    color: colors.textMuted,
    fontWeight: '700',
  },
  joinCard: {
    width: '100%',
    maxWidth: 420,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
    padding: spacing.xl,
    backgroundColor: colors.card,
    borderRadius: radii.md,
  },
  // PrimaryButton se estira al ancho del contenedor: sin un ancho propio, centrado en la
  // tarjeta, se encoge al texto (y al spinner mientras conecta).
  joinButton: {
    width: '100%',
    maxWidth: 280,
  },
  // Con algo fijado la sala usa todo el ancho (el tope de 960 deja la pantalla
  // chica) y el padding se achica: en un celular sumaba casi 50 px por lado.
  containerStage: {
    padding: spacing.sm,
  },
  roomStage: {
    maxWidth: '100%',
    padding: spacing.sm,
  },
  participantScroll: {
    flex: 1,
    minHeight: 0,
  },
  participantScrollContent: {
    flexGrow: 1,
    justifyContent: 'center',
    paddingRight: spacing.sm,
  },
  // Todos los recuadros tienen el formato de la cámara, con o sin video, para que midan lo mismo.
  // Antes de medir el ancho disponible (primer render) se usa un ancho fijo sin estirar.
  // El ancho lo calcula el escenario para que el 16:9 entre a lo ancho y a lo alto.
  participantName: {
    fontWeight: '700',
    maxWidth: '100%',
  },
  controls: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    alignSelf: 'center',
    gap: spacing.sm,
    marginTop: spacing.sm,
  },
  control: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 22,
    backgroundColor: colors.iconButtonHover,
  },
  controlActive: {
    backgroundColor: colors.dangerSurface,
  },
  controlOn: {
    backgroundColor: colors.success,
  },
  leaveControl: {
    backgroundColor: colors.danger,
  },
  notice: {
    textAlign: 'center',
  },
  error: {
    textAlign: 'center',
    color: colors.danger,
  },
});
