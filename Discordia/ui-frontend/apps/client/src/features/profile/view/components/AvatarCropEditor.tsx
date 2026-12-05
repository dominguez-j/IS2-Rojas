import {useCallback, useState} from 'react';
import {
  Image,
  Platform,
  StyleSheet,
  useWindowDimensions,
  View,
} from 'react-native';
import Svg, {Circle, Path} from 'react-native-svg';
import type {AvatarCrop} from '@discordia/contracts';
import {
  CustomScroll,
  SecondaryButton,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';
import {FadeModal} from '../../../../shared/components/FadeModal';
import {
  applyRecorteGesture,
  constrainRecorte,
  recorteGeometry,
  type RecorteGesture,
  type RecorteState,
} from '../../model/avatarRecorte';
import {RecorteSurface} from './RecorteSurface';

export function AvatarCropEditor({
  uri,
  initialCrop,
  onCancel,
  onConfirm,
}: {
  uri: string;
  initialCrop: AvatarCrop;
  onCancel: () => void;
  onConfirm: (crop: AvatarCrop) => void;
}) {
  const {width, height} = useWindowDimensions();
  const size = Math.max(
    80,
    Math.min(640, width - spacing.xl * 2, height - 300),
  );
  // El ancla usa proporciones para conservar el encuadre al rotar la pantalla.
  const [draft, setDraft] = useState<RecorteState>({
    crop: constrainRecorte(initialCrop),
    anchor: {x: 0.5, y: 0.5},
  });
  const state = {
    ...draft,
    anchor: {x: draft.anchor.x * size, y: draft.anchor.y * size},
  };
  const gesture = useCallback(
    (change: RecorteGesture) =>
      setDraft(previous => {
        const next = applyRecorteGesture(
          {
            ...previous,
            anchor: {x: previous.anchor.x * size, y: previous.anchor.y * size},
          },
          change,
          size,
        );
        return {
          ...next,
          anchor: {x: next.anchor.x / size, y: next.anchor.y / size},
        };
      }),
    [size],
  );
  const {diameter, imageWidth, imageHeight, left, top} = recorteGeometry(
    state,
    size,
  );
  const radius = diameter / 2;
  const {x, y} = state.anchor;
  const shade = `M0 0H${size}V${size}H0Z M${x - radius} ${y}a${radius} ${radius} 0 1 0 ${diameter} 0a${radius} ${radius} 0 1 0 ${-diameter} 0Z`;
  return (
    <FadeModal
      visible
      animated={false}
      onClose={onCancel}
      testID="profile-avatar-crop">
      <View
        style={[
          styles.card,
          {width: size + spacing.md * 2, maxHeight: height * 0.96},
        ]}>
        <CustomScroll
          style={{flexShrink: 1}}
          contentContainerStyle={{gap: spacing.sm}}>
          <Text variant="title">Recortar foto</Text>
          <Text variant="body">
            {Platform.OS === 'web'
              ? 'Arrastrá el círculo. Acercá con la rueda o separando dos dedos.'
              : 'Arrastrá el círculo. Separá dos dedos para acercar y juntalos para alejar.'}
          </Text>
          <View style={styles.canvas}>
            <RecorteSurface size={size} onGesture={gesture}>
              <View pointerEvents="none" style={StyleSheet.absoluteFill}>
                <Image
                  source={{uri}}
                  resizeMode="stretch"
                  style={{
                    position: 'absolute',
                    width: imageWidth,
                    height: imageHeight,
                    left,
                    top,
                  }}
                  accessible={false}
                />
              </View>
              <Svg
                width={size}
                height={size}
                style={StyleSheet.absoluteFill}
                pointerEvents="none">
                <Path
                  d={shade}
                  fill={colors.background}
                  fillOpacity={0.7}
                  fillRule="evenodd"
                />
                <Circle
                  cx={x}
                  cy={y}
                  r={radius}
                  fill="none"
                  stroke={colors.textPrimary}
                  strokeWidth={2}
                />
              </Svg>
            </RecorteSurface>
          </View>
          <View style={styles.row}>
            <View style={styles.action}>
              <SecondaryButton
                title="Alejar"
                onPress={() => gesture({dx: 0, dy: 0, zoom: 1 / 1.2})}
              />
            </View>
            <View style={styles.action}>
              <SecondaryButton
                title="Centrar"
                onPress={() =>
                  setDraft({
                    crop: {
                      ...initialCrop,
                      centerX: 5000,
                      centerY: 5000,
                      radius: 10000,
                    },
                    anchor: {x: 0.5, y: 0.5},
                  })
                }
              />
            </View>
            <View style={styles.action}>
              <SecondaryButton
                title="Acercar"
                onPress={() => gesture({dx: 0, dy: 0, zoom: 1.2})}
              />
            </View>
          </View>
        </CustomScroll>
        <View style={styles.row}>
          <View style={styles.action}>
            <SecondaryButton
              title="Cancelar"
              accessibilityLabel="Cancelar recorte"
              onPress={onCancel}
              textColor={colors.textPrimary}
            />
          </View>
          <View style={styles.action}>
            <SecondaryButton
              title="Recortar"
              onPress={() => onConfirm(draft.crop)}
              textColor={colors.accent}
            />
          </View>
        </View>
      </View>
    </FadeModal>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.card,
    borderRadius: radii.md,
    padding: spacing.md,
    gap: spacing.sm,
  },
  canvas: {
    backgroundColor: colors.input,
    borderRadius: radii.md,
    overflow: 'hidden',
  },
  row: {flexDirection: 'row', gap: spacing.sm},
  action: {flex: 1, minWidth: 0},
});
