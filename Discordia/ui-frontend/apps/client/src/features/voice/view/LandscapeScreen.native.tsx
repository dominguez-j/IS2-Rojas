import * as ScreenOrientation from 'expo-screen-orientation';
import {StatusBar} from 'expo-status-bar';
import {useEffect} from 'react';
import {Modal, Pressable, StyleSheet, View} from 'react-native';

import {Icon, colors, spacing} from '@discordia/design-system';
import type {VideoTrack} from 'livekit-client';

import {VoiceVideoView} from './VoiceVideoView';

/** En el celular la pantalla compartida fijada se puede ver a pantalla completa. */
export const LANDSCAPE_FULLSCREEN = true;

/**
 * Pantalla compartida a pantalla completa y en horizontal, como la de la compu que
 * la transmite. Al cerrarla (botón o "atrás") el celular vuelve a vertical; si la
 * transmisión termina o se sale de la llamada, el desmontaje también lo vuelve.
 */
export function LandscapeScreen({
  track,
  name,
  onExit,
}: {
  track: VideoTrack;
  name: string;
  onExit: () => void;
}) {
  useEffect(() => {
    void ScreenOrientation.lockAsync(
      ScreenOrientation.OrientationLock.LANDSCAPE,
    ).catch(() => undefined);
    return () => {
      void ScreenOrientation.lockAsync(
        ScreenOrientation.OrientationLock.PORTRAIT_UP,
      ).catch(() => undefined);
    };
  }, []);

  return (
    <Modal
      visible
      animationType="fade"
      statusBarTranslucent
      navigationBarTranslucent
      supportedOrientations={['landscape', 'portrait']}
      onRequestClose={onExit}>
      <StatusBar hidden />
      <View style={styles.root} testID="voice-screen-fullscreen">
        <VoiceVideoView track={track} fit="contain" />
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Salir de pantalla completa de ${name}`}
          onPress={onExit}
          hitSlop={spacing.sm}
          style={({pressed}) => [styles.exit, pressed ? styles.pressed : null]}>
          <Icon
            name="fullscreenExit"
            color={colors.textPrimary}
            width={20}
            height={20}
          />
        </Pressable>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
    backgroundColor: '#000',
  },
  exit: {
    position: 'absolute',
    top: spacing.md,
    right: spacing.md,
    width: 40,
    height: 40,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 20,
    backgroundColor: colors.backgroundTranslucent,
  },
  pressed: {
    opacity: 0.7,
  },
});
