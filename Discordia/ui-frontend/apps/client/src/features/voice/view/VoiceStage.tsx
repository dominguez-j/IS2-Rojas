import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type ReactNode,
  type RefObject,
} from 'react';
import {
  Pressable,
  StyleSheet,
  View,
  type LayoutChangeEvent,
} from 'react-native';
// Solo para la tira horizontal bajo el fijado: CustomScroll es vertical.
// eslint-disable-next-line no-restricted-imports
import {ScrollView} from 'react-native';

import {
  Avatar,
  Icon,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';
import type {IconName} from '@discordia/design-system';
import type {VideoTrack} from 'livekit-client';

import type {useVoiceParticipantAvatars} from '../viewmodel/useVoiceParticipantAvatars';
import {VoiceVideoView} from './VoiceVideoView';
import {LANDSCAPE_FULLSCREEN, LandscapeScreen} from './LandscapeScreen';
import {useElementFullscreen} from './useElementFullscreen';

/**
 * Recuadros de una sala de voz, compartidos por el canal de voz del servidor y la
 * llamada privada: grilla pareja, escenario para lo fijado (la pantalla de otro se
 * fija sola), pantalla completa y los controles de audio sobre cada video.
 */

/** Participante con lo necesario para mostrarlo: nombre y avatar resueltos. */
export type StageParticipant = ReturnType<
  typeof useVoiceParticipantAvatars
>[number];

/** Ancho mínimo de un recuadro de la grilla; define cuántas columnas entran. */
const MIN_TILE_WIDTH = 220;
/** Recuadros de la tira que queda debajo del participante fijado. */
const STRIP_TILE_WIDTH = 160;
const TILE_GAP = spacing.md;

/** Un recuadro de la sala: la persona (cámara o avatar) o la pantalla que comparte. */
export interface LayoutTile {
  key: string;
  kind: 'person' | 'screen';
  participant: StageParticipant;
}

/** Las pantallas van primero: en la grilla son lo que más interesa ver. */
export function layoutTiles(participants: StageParticipant[]): LayoutTile[] {
  const screens = participants
    .filter(participant => participant.screen)
    .map(participant => ({
      key: `${participant.username}:screen`,
      kind: 'screen' as const,
      participant,
    }));
  const people = participants.map(participant => ({
    key: participant.username,
    kind: 'person' as const,
    participant,
  }));
  return [...screens, ...people];
}

/**
 * Recuadro fijado. Cuando otro empieza a compartir pantalla, esa pantalla se fija
 * sola. La propia no, porque mostrarse la pantalla a uno mismo en grande la repite
 * en espejo. Es solo de esta vista.
 */
export function usePinnedTile(tiles: LayoutTile[]) {
  const [pinnedKey, setPinnedKey] = useState<string | null>(null);
  const remoteScreens = tiles
    .filter(tile => tile.kind === 'screen' && !tile.participant.isLocal)
    .map(tile => tile.key)
    .join('\n');
  const seenScreensRef = useRef<string[]>([]);
  useEffect(() => {
    const current = remoteScreens ? remoteScreens.split('\n') : [];
    const started = current.find(key => !seenScreensRef.current.includes(key));
    seenScreensRef.current = current;
    if (started) setPinnedKey(started);
  }, [remoteScreens]);

  const togglePin = useCallback(
    (key: string) => setPinnedKey(current => (current === key ? null : key)),
    [],
  );
  const unpin = useCallback(() => setPinnedKey(null), []);
  return {
    pinned: tiles.find(tile => tile.key === pinnedKey) ?? null,
    togglePin,
    unpin,
  };
}

/**
 * Grilla de recuadros iguales. Las columnas se reparten para que las filas
 * queden parejas (4 → 2×2, 5 → 3+2) y la última fila se centra con el mismo
 * ancho, en lugar de estirar al que queda solo. Tocar un recuadro lo fija: pasa
 * al escenario, que ocupa todo el espacio de la sala, y los demás quedan en una
 * tira centrada debajo.
 */
export function VoiceStage({
  tiles,
  pinned,
  onTogglePin,
  onUnpin,
  userName,
  userInitials,
  onToggleLocalMute,
  onToggleScreenAudio,
  onToggleOwnScreenAudio,
}: {
  tiles: LayoutTile[];
  pinned: LayoutTile | null;
  onTogglePin: (key: string) => void;
  onUnpin: () => void;
  userName: string;
  userInitials: string;
  onToggleLocalMute: (username: string) => void;
  onToggleScreenAudio: (username: string) => void;
  /** Corta para todos el audio de la pantalla propia, sin dejar de compartir. */
  onToggleOwnScreenAudio: () => void;
}) {
  const [size, setSize] = useState({width: 0, height: 0});
  const stageRef = useRef<View>(null);
  const fullscreen = useElementFullscreen(stageRef);
  // En el celular solo la pantalla compartida va a pantalla completa (en horizontal):
  // es lo que llega apaisado desde la compu; una cámara de celular quedaría chica.
  const pinnedScreen =
    LANDSCAPE_FULLSCREEN && pinned?.kind === 'screen'
      ? pinned.participant.screen
      : undefined;
  // Se guarda la pista y no un booleano: si la transmisión termina, no se reabre
  // sola con la próxima.
  const [landscapeTrack, setLandscapeTrack] = useState<VideoTrack | null>(null);
  const landscape = !!pinnedScreen && landscapeTrack === pinnedScreen;
  const exitLandscape = useCallback(() => {
    setLandscapeTrack(null);
    onUnpin();
  }, [onUnpin]);

  const onLayout = (event: LayoutChangeEvent) => {
    const {width, height} = event.nativeEvent.layout;
    setSize({width, height});
  };
  const render = (
    tile: LayoutTile,
    tileSize: TileSize,
    tileWidth?: number,
    stage?: {ref: RefObject<View | null>; actions: ReactNode},
  ) => {
    const {participant} = tile;
    const name = participant.isLocal ? userName : participant.displayName;
    if (tile.kind === 'screen' && participant.screen) {
      return (
        <ScreenTile
          key={tile.key}
          track={participant.screen}
          name={name}
          size={tileSize}
          width={tileWidth}
          pinned={tile === pinned}
          onPress={() => onTogglePin(tile.key)}
          tileRef={stage?.ref}
          actions={stage?.actions}
          ownAudio={
            participant.isLocal && participant.screenAudio
              ? {
                  muted: !!participant.screenAudioMuted,
                  onToggle: onToggleOwnScreenAudio,
                }
              : undefined
          }
          audio={
            !participant.isLocal && participant.screenAudio
              ? {
                  muted: !!participant.screenLocallyMuted,
                  onToggle: () => onToggleScreenAudio(participant.username),
                }
              : undefined
          }
        />
      );
    }
    return (
      <ParticipantTile
        key={tile.key}
        participant={participant}
        name={name}
        initials={
          participant.isLocal
            ? userInitials
            : initialsOf(participant.displayName)
        }
        size={tileSize}
        width={tileWidth}
        pinned={tile === pinned}
        onPress={() => onTogglePin(tile.key)}
        tileRef={stage?.ref}
        actions={stage?.actions}
        onToggleLocalMute={() => onToggleLocalMute(participant.username)}
      />
    );
  };

  if (pinned) {
    const others = tiles.filter(tile => tile !== pinned);
    // El escenario es el recuadro 16:9 más grande que entra en el alto que deja la tira.
    const stripHeight =
      others.length > 0
        ? Math.ceil((STRIP_TILE_WIDTH * 9) / 16) + TILE_GAP + 4
        : 0;
    const stageWidth = Math.floor(
      Math.min(size.width, (Math.max(0, size.height - stripHeight) * 16) / 9),
    );
    const actions = (
      <>
        {fullscreen.supported ? (
          <TileAction
            icon={fullscreen.active ? 'fullscreenExit' : 'fullscreen'}
            label={
              fullscreen.active
                ? 'Salir de pantalla completa'
                : 'Ver en pantalla completa'
            }
            onPress={fullscreen.toggle}
          />
        ) : pinnedScreen ? (
          <TileAction
            icon="fullscreen"
            label="Ver en pantalla completa"
            onPress={() => setLandscapeTrack(pinnedScreen)}
          />
        ) : null}
        <TileAction icon="pinOff" label="Desanclar" onPress={onUnpin} />
      </>
    );
    return (
      <View style={styles.stage} onLayout={onLayout} testID="voice-stage">
        <View style={styles.stageMain}>
          {render(pinned, 'large', stageWidth > 0 ? stageWidth : undefined, {
            ref: stageRef,
            actions,
          })}
        </View>
        {others.length > 0 ? (
          <ScrollView
            horizontal
            showsHorizontalScrollIndicator={false}
            style={styles.stripScroll}
            contentContainerStyle={styles.strip}
            testID="voice-participant-strip">
            {others.map(tile => render(tile, 'small', STRIP_TILE_WIDTH))}
          </ScrollView>
        ) : null}
        {landscape && pinnedScreen ? (
          <LandscapeScreen
            track={pinnedScreen}
            name={
              pinned.participant.isLocal
                ? userName
                : pinned.participant.displayName
            }
            onExit={exitLandscape}
          />
        ) : null}
      </View>
    );
  }

  const tileWidth =
    size.width > 0 ? gridTileWidth(size.width, tiles.length) : undefined;
  return (
    <View
      style={styles.grid}
      onLayout={onLayout}
      testID="voice-participant-grid">
      {tiles.map(tile => render(tile, 'regular', tileWidth))}
    </View>
  );
}

/** Botón redondo sobre el video, fuera del área que fija el recuadro. */
function TileAction({
  icon,
  label,
  onPress,
  active = false,
}: {
  icon: IconName;
  label: string;
  onPress: () => void;
  active?: boolean;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{selected: active}}
      onPress={onPress}
      style={({pressed}) => [
        styles.tileAction,
        active ? styles.tileActionActive : null,
        pressed ? styles.tileActionPressed : null,
      ]}>
      <Icon
        name={icon}
        color={active ? colors.danger : colors.textPrimary}
        width={18}
        height={18}
      />
    </Pressable>
  );
}

/** Columnas máximas que entran y, con ellas, la menor cantidad de filas parejas. */
function gridTileWidth(width: number, count: number): number {
  const maxColumns = Math.max(
    1,
    Math.floor((width + TILE_GAP) / (MIN_TILE_WIDTH + TILE_GAP)),
  );
  const rows = Math.ceil(count / maxColumns);
  const columns = Math.max(1, Math.ceil(count / rows));
  return Math.floor((width - TILE_GAP * (columns - 1)) / columns);
}

type TileSize = 'large' | 'regular' | 'small';

function ParticipantTile({
  participant,
  name,
  initials,
  size,
  width,
  pinned,
  onPress,
  tileRef,
  actions,
  onToggleLocalMute,
}: {
  participant: StageParticipant;
  name: string;
  initials: string;
  size: TileSize;
  width?: number;
  pinned: boolean;
  onPress: () => void;
  /** El recuadro del escenario: es el que pasa a pantalla completa. */
  tileRef?: RefObject<View | null>;
  /** Controles del escenario, a la izquierda del de silenciar. */
  actions?: ReactNode;
  onToggleLocalMute: () => void;
}) {
  const small = size === 'small';
  const tileStyle = [
    styles.participantTile,
    tileBox(width),
    size === 'large' ? styles.participantTileLarge : null,
    small ? styles.participantTileSmall : null,
    participant.speaking ? styles.participantSpeaking : null,
  ];

  return (
    <View ref={tileRef} style={tileStyle} testID="voice-participant-tile">
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={
          pinned ? `Dejar de fijar a ${name}` : `Fijar a ${name}`
        }
        accessibilityState={{selected: pinned}}
        onPress={onPress}
        style={styles.participantPinControl}>
        {participant.video ? (
          <>
            <VoiceVideoView
              track={participant.video}
              mirror={participant.isLocal}
            />
            <View
              style={[
                styles.videoCaption,
                small ? styles.videoCaptionSmall : null,
              ]}>
              <Text
                variant={small ? 'hint' : 'body'}
                style={styles.participantName}
                numberOfLines={1}>
                {name}
              </Text>
              {participant.deafened ? (
                <Icon
                  name="headphonesOff"
                  color={colors.danger}
                  width={14}
                  height={14}
                />
              ) : participant.muted ? (
                <Icon
                  name="microphoneOff"
                  color={colors.danger}
                  width={14}
                  height={14}
                />
              ) : null}
              {participant.locallyMuted ? (
                <Icon
                  name="volumeOff"
                  color={colors.danger}
                  width={14}
                  height={14}
                />
              ) : null}
            </View>
          </>
        ) : (
          <View style={styles.avatarContent}>
            <Avatar
              label={initials}
              color={participant.avatarColor}
              uri={participant.avatarUri}
              crop={participant.avatarCrop}
              size={small ? 36 : size === 'large' ? 96 : 64}
              testID="voice-participant-avatar"
            />
            <Text
              variant={small ? 'hint' : 'body'}
              style={styles.participantName}
              numberOfLines={1}>
              {name}
            </Text>
            {small ? null : (
              <Text variant="hint" style={styles.connectionStatus}>
                {participant.locallyMuted
                  ? 'Silenciado para vos'
                  : participant.deafened
                    ? 'Ensordecido'
                    : participant.muted
                      ? 'Micrófono silenciado'
                      : 'En la sala'}
              </Text>
            )}
          </View>
        )}
      </Pressable>
      {actions || !participant.isLocal ? (
        <View style={styles.tileActions}>
          {actions}
          {!participant.isLocal ? (
            <TileAction
              icon={participant.locallyMuted ? 'volumeOff' : 'volumeOn'}
              label={
                participant.locallyMuted
                  ? `Volver a escuchar a ${name}`
                  : `Silenciar a ${name} para mí`
              }
              active={!!participant.locallyMuted}
              onPress={onToggleLocalMute}
            />
          ) : null}
        </View>
      ) : null}
    </View>
  );
}

/**
 * Pantalla compartida: entera (sin recortar). Si trae audio, tiene su propio
 * botón para dejar de escucharla sin silenciar el micrófono de la persona.
 */
function ScreenTile({
  track,
  name,
  size,
  width,
  pinned,
  onPress,
  tileRef,
  actions,
  ownAudio,
  audio,
}: {
  track: VideoTrack;
  name: string;
  size: TileSize;
  width?: number;
  pinned: boolean;
  onPress: () => void;
  tileRef?: RefObject<View | null>;
  actions?: ReactNode;
  /** La pantalla propia con audio: cortarlo afecta a todos los que la miran. */
  ownAudio?: {muted: boolean; onToggle: () => void};
  /** La pantalla de otro con audio: silenciarla es solo para el usuario local. */
  audio?: {muted: boolean; onToggle: () => void};
}) {
  const small = size === 'small';
  // Las acciones van fuera del área que fija: un botón no puede contener otro.
  return (
    <View
      ref={tileRef}
      style={[
        styles.participantTile,
        tileBox(width),
        size === 'large' ? styles.participantTileLarge : null,
        small ? styles.participantTileSmall : null,
      ]}
      testID="voice-screen-tile">
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={
          pinned
            ? `Dejar de fijar la pantalla de ${name}`
            : `Fijar la pantalla de ${name}`
        }
        accessibilityState={{selected: pinned}}
        onPress={onPress}
        style={styles.participantPinControl}>
        <VoiceVideoView track={track} fit="contain" />
        <View
          style={[
            styles.videoCaption,
            small ? styles.videoCaptionSmall : null,
          ]}>
          <Icon
            name="screenShare"
            color={colors.textPrimary}
            width={14}
            height={14}
          />
          <Text
            variant={small ? 'hint' : 'body'}
            style={styles.participantName}
            numberOfLines={1}>
            {`Pantalla de ${name}`}
          </Text>
          {audio?.muted || ownAudio?.muted ? (
            <Icon
              name="volumeOff"
              color={colors.danger}
              width={14}
              height={14}
            />
          ) : null}
        </View>
      </Pressable>
      {actions || audio || ownAudio ? (
        <View style={styles.tileActions}>
          {actions}
          {ownAudio ? (
            <TileAction
              icon={ownAudio.muted ? 'volumeOff' : 'volumeOn'}
              label={
                ownAudio.muted
                  ? 'Volver a transmitir el audio de tu pantalla'
                  : 'Cortar el audio de tu pantalla para todos'
              }
              active={ownAudio.muted}
              onPress={ownAudio.onToggle}
            />
          ) : null}
          {audio ? (
            <TileAction
              icon={audio.muted ? 'volumeOff' : 'volumeOn'}
              label={
                audio.muted
                  ? `Volver a escuchar la pantalla de ${name}`
                  : `Silenciar la pantalla de ${name} para mí`
              }
              active={audio.muted}
              onPress={audio.onToggle}
            />
          ) : null}
        </View>
      ) : null}
    </View>
  );
}

/**
 * Ancho y alto explícitos en 16:9. Con solo `aspectRatio`, en Android la grilla (fila que
 * envuelve dentro de un scroll) dejaba los recuadros con el alto del borde: líneas finas.
 */
function tileBox(width = MIN_TILE_WIDTH) {
  return {width, height: Math.round((width * 9) / 16)};
}

function initialsOf(username: string): string {
  return username.slice(0, 2).toUpperCase();
}

const styles = StyleSheet.create({
  grid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    gap: TILE_GAP,
  },
  stage: {
    flex: 1,
    minHeight: 0,
    gap: TILE_GAP,
  },
  stageMain: {
    flex: 1,
    minHeight: 0,
    alignItems: 'center',
    justifyContent: 'center',
  },
  stripScroll: {
    flexGrow: 0,
  },
  strip: {
    flexGrow: 1,
    justifyContent: 'center',
    gap: spacing.sm,
  },
  participantTile: {
    overflow: 'hidden',
    backgroundColor: colors.background,
    borderRadius: radii.md,
    borderWidth: 2,
    borderColor: 'transparent',
  },
  participantPinControl: {
    ...StyleSheet.absoluteFill,
    justifyContent: 'flex-end',
  },
  participantTileLarge: {
    alignSelf: 'center',
  },
  participantTileSmall: {
    borderRadius: radii.sm,
  },
  avatarContent: {
    ...StyleSheet.absoluteFill,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.xs,
    padding: spacing.sm,
  },
  videoCaption: {
    flexDirection: 'row',
    alignItems: 'center',
    alignSelf: 'flex-start',
    maxWidth: '90%',
    gap: spacing.xs,
    margin: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: colors.overlay,
  },
  videoCaptionSmall: {
    margin: spacing.xs,
    paddingHorizontal: spacing.xs,
    paddingVertical: 2,
  },
  participantSpeaking: {
    borderColor: colors.success,
  },
  tileActions: {
    position: 'absolute',
    top: spacing.sm,
    right: spacing.sm,
    zIndex: 1,
    flexDirection: 'row',
    gap: spacing.xs,
  },
  tileAction: {
    width: 36,
    height: 36,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 18,
    backgroundColor: colors.backgroundTranslucent,
  },
  tileActionActive: {
    backgroundColor: colors.dangerSurface,
  },
  tileActionPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  participantName: {
    fontWeight: '700',
    maxWidth: '100%',
  },
  connectionStatus: {
    color: colors.success,
  },
});
