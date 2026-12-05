import {BlurView} from 'expo-blur';
import {Pressable, StyleSheet, View} from 'react-native';

export type ModalBackdropProps = {
  accessibilityLabel: string;
  blurred?: boolean;
  dimOpacity?: number;
  onPress?: () => void;
  testID?: string;
};

export function ModalBackdrop({
  accessibilityLabel,
  blurred = true,
  dimOpacity = 0.35,
  onPress,
  testID,
}: ModalBackdropProps) {
  return (
    <View style={styles.container}>
      {blurred ? (
        <BlurView
          intensity={50}
          tint="dark"
          style={[StyleSheet.absoluteFill, styles.blur]}
          testID={testID ? `${testID}-blur` : undefined}
        />
      ) : null}
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={accessibilityLabel}
        onPress={onPress}
        style={[
          StyleSheet.absoluteFill,
          styles.dimLayer,
          {backgroundColor: `rgba(0, 0, 0, ${dimOpacity})`},
        ]}
        testID={testID}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    ...StyleSheet.absoluteFill,
    pointerEvents: 'box-none',
  },
  blur: {
    pointerEvents: 'none',
  },
  dimLayer: {
    zIndex: 1,
  },
});
