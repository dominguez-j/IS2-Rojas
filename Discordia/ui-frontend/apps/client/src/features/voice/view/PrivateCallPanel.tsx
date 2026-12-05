import {Pressable, StyleSheet, View, useWindowDimensions} from 'react-native';

import type {AvatarCrop} from '@discordia/contracts';
import {
  Avatar,
  CustomScroll,
  Icon,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import type {VoiceParticipant} from '../model/VoiceModel';
import {usePrivateCalls} from '../viewmodel/usePrivateCalls';
import {useVoiceSession, type VoiceSession} from '../viewmodel/useVoiceSession';
import {
  VoiceStage,
  layoutTiles,
  usePinnedTile,
  type LayoutTile,
  type StageParticipant,
} from './VoiceStage';

/** Lo que se muestra de cada participante: el otro de la conversación o el usuario local. */
interface CallParticipantView {
  name: string;
  initials: string;
  color?: string;
  photo?: string | null;
  crop?: AvatarCrop | null;
}

/** Mismo estado de audio que la barra de voz: silenciar y ensordecer funcionan igual en una llamada. */
interface AudioControlProps {
  muted: boolean;
  deafened: boolean;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
}

/**
 * Panel de la llamada privada dentro de su conversación. Mientras suena muestra
 * al otro con "Cancelar"; ya activa, los recuadros de cada participante y los
 * controles. También muestra el aviso de cómo terminó (rechazada, sin respuesta).
 * Lo monta `DmConversationPanel` solo en la conversación de la llamada.
 */
export function PrivateCallPanel({
  conversationId,
  peer,
  local,
  muted,
  deafened,
  onToggleMute,
  onToggleDeafen,
}: {
  conversationId: string;
  peer: CallParticipantView;
  local: CallParticipantView;
} & AudioControlProps) {
  const {phase, current, notice, hangUp, dismissNotice} = usePrivateCalls();
  const session = useVoiceSession();
  const audio = {muted, deafened, onToggleMute, onToggleDeafen};

  const call = current?.conversationId === conversationId ? current : null;
  const noticeHere = notice?.conversationId === conversationId ? notice : null;
  // Un error de conexión ya llega como aviso al cortar la llamada: el de la sesión
  // solo se muestra mientras la llamada sigue activa para no repetirlo.
  const sessionError =
    call && session.error?.channelId === `dm:${conversationId}`
      ? session.error.message
      : null;

  if (!call && !noticeHere) return null;

  return (
    <View style={styles.panel} testID="private-call-panel">
      {call && phase === 'outgoing' ? (
        <RingingView
          video={call.video}
          peer={peer}
          audio={audio}
          onCancel={() => void hangUp()}
        />
      ) : null}
      {call && phase === 'active' ? (
        <ActiveView
          session={session}
          peer={peer}
          local={local}
          audio={audio}
          onHangUp={() => void hangUp()}
        />
      ) : null}
      {sessionError ? (
        <Text variant="error" style={styles.center}>
          {sessionError}
        </Text>
      ) : null}
      {noticeHere ? (
        <View style={styles.notice} testID="private-call-notice">
          <Text variant="body" style={styles.noticeText}>
            {noticeHere.message}
          </Text>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cerrar aviso"
            style={styles.dismiss}
            onPress={dismissNotice}>
            <Icon
              name="close"
              color={colors.textMuted}
              width={18}
              height={18}
            />
          </Pressable>
        </View>
      ) : null}
    </View>
  );
}

function RingingView({
  video,
  peer,
  audio,
  onCancel,
}: {
  video: boolean;
  peer: CallParticipantView;
  audio: AudioControlProps;
  onCancel: () => void;
}) {
  return (
    <View style={styles.ringing} testID="private-call-ringing">
      <Avatar
        label={peer.initials}
        color={peer.color ?? colors.accent}
        uri={peer.photo ?? null}
        crop={peer.crop ?? null}
        size={72}
        testID="private-call-peer-avatar"
      />
      <Text variant="body" style={styles.center}>
        {video ? `Videollamando a ${peer.name}…` : `Llamando a ${peer.name}…`}
      </Text>
      <View style={styles.controls}>
        <AudioButtons {...audio} />
      </View>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Cancelar llamada"
        style={({pressed}) => [styles.hangUp, pressed && styles.pressed]}
        onPress={onCancel}>
        <Icon name="call" color={colors.textPrimary} width={20} height={20} />
        <Text variant="button" style={styles.hangUpText}>
          Cancelar llamada
        </Text>
      </Pressable>
    </View>
  );
}

/**
 * La sala ocupa hasta esta fracción del alto de la ventana, y nunca menos que el
 * mínimo: la conversación sigue visible debajo. Con algo fijado se usa entera, para
 * que el escenario entre sin scroll.
 */
const TILES_HEIGHT_RATIO = 0.4;
const STAGE_HEIGHT_RATIO = 0.55;
const TILES_MIN_HEIGHT = 96;

/** Datos de cada participante como los espera el escenario compartido. */
function stageParticipants(
  participants: VoiceParticipant[],
  peer: CallParticipantView,
  local: CallParticipantView,
): StageParticipant[] {
  return participants.map(participant => {
    const view = participant.isLocal ? local : peer;
    return {
      ...participant,
      displayName: view.name,
      avatarUri: view.photo ?? null,
      avatarCrop: view.crop ?? null,
      avatarColor: view.color ?? colors.accent,
    };
  });
}

function ActiveView({
  session,
  peer,
  local,
  audio,
  onHangUp,
}: {
  session: VoiceSession;
  peer: CallParticipantView;
  local: CallParticipantView;
  audio: AudioControlProps;
  onHangUp: () => void;
}) {
  // Con zoom del navegador (o una ventana baja) la grilla scrollea y los controles
  // quedan afuera del scroll, sin achicarse, como en la sala de voz del servidor.
  const {height} = useWindowDimensions();
  const tiles = layoutTiles(
    stageParticipants(session.participants, peer, local),
  );
  const {pinned, togglePin, unpin} = usePinnedTile(tiles);
  const stage = (pinnedTile: LayoutTile | null) => (
    <VoiceStage
      tiles={tiles}
      pinned={pinnedTile}
      onTogglePin={togglePin}
      onUnpin={unpin}
      userName={local.name}
      userInitials={local.initials}
      onToggleLocalMute={session.toggleParticipantMute}
      onToggleScreenAudio={session.toggleScreenAudioMute}
      onToggleOwnScreenAudio={() => void session.toggleOwnScreenAudio()}
    />
  );
  return (
    <View style={styles.active}>
      {session.status === 'connecting' ? (
        <Text variant="muted" style={styles.center}>
          Conectando…
        </Text>
      ) : pinned ? (
        <View
          style={{
            height: Math.max(TILES_MIN_HEIGHT, height * STAGE_HEIGHT_RATIO),
          }}
          testID="private-call-tiles">
          {stage(pinned)}
        </View>
      ) : (
        // `contentSized`: en Android un ScrollView con `flex: 1` dentro de un contenedor
        // sin alto propio queda en 0 y los recuadros se aplastan; en web no pasa.
        <CustomScroll
          contentSized
          style={[
            styles.tilesScroll,
            {
              maxHeight: Math.max(
                TILES_MIN_HEIGHT,
                height * TILES_HEIGHT_RATIO,
              ),
            },
          ]}
          testID="private-call-tiles-scroll">
          <View testID="private-call-tiles">{stage(null)}</View>
        </CustomScroll>
      )}
      <View style={styles.controls} testID="private-call-controls">
        <AudioButtons {...audio} />
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={
            session.cameraOn ? 'Apagar cámara' : 'Prender cámara'
          }
          accessibilityState={{selected: session.cameraOn}}
          style={[styles.control, session.cameraOn ? styles.controlOn : null]}
          onPress={() => void session.toggleCamera()}>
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
            style={[
              styles.control,
              session.screenSharing ? styles.controlOn : null,
            ]}
            onPress={() => void session.toggleScreenShare()}>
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
          accessibilityLabel="Colgar"
          style={[styles.control, styles.hangUpControl]}
          onPress={onHangUp}>
          <Icon name="call" color={colors.textPrimary} width={20} height={20} />
        </Pressable>
      </View>
    </View>
  );
}

/**
 * Micrófono y ensordecer con el mismo aspecto y etiquetas que el canal de voz. Como allá,
 * ensordecer deshabilita el micrófono.
 */
function AudioButtons({
  muted,
  deafened,
  onToggleMute,
  onToggleDeafen,
}: AudioControlProps) {
  return (
    <>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={muted ? 'Activar micrófono' : 'Silenciar micrófono'}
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
        accessibilityLabel={deafened ? 'Dejar de ensordecer' : 'Ensordecer'}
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
    </>
  );
}

const styles = StyleSheet.create({
  panel: {
    flexShrink: 1,
    minHeight: 0,
    marginHorizontal: spacing.md,
    marginTop: spacing.sm,
    padding: spacing.md,
    gap: spacing.md,
    backgroundColor: colors.card,
    borderRadius: radii.md,
  },
  center: {
    textAlign: 'center',
  },
  ringing: {
    alignItems: 'center',
    gap: spacing.sm,
  },
  hangUp: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.xs,
    minHeight: minTouchTarget,
    paddingHorizontal: spacing.lg,
    borderRadius: radii.md,
    backgroundColor: colors.danger,
  },
  hangUpText: {
    color: colors.textPrimary,
  },
  active: {
    flexShrink: 1,
    minHeight: 0,
    gap: spacing.md,
  },
  tilesScroll: {
    flexGrow: 0,
    flexShrink: 1,
    minHeight: 0,
  },
  controls: {
    flexShrink: 0,
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    gap: spacing.sm,
  },
  control: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 22,
    backgroundColor: colors.iconButtonHover,
  },
  controlOn: {
    backgroundColor: colors.success,
  },
  controlActive: {
    backgroundColor: colors.dangerSurface,
  },
  hangUpControl: {
    backgroundColor: colors.danger,
  },
  notice: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  noticeText: {
    flex: 1,
    minWidth: 0,
  },
  dismiss: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
  pressed: {
    opacity: 0.8,
  },
});
