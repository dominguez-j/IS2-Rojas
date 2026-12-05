import {useState} from 'react';
import {Image, StyleSheet, View, type ImageSourcePropType} from 'react-native';

import {colors} from '../tokens';
import {Text} from './Text';
import {isValidAvatarCrop, type AvatarCrop} from '@discordia/contracts';

export type AvatarProps = {
  label: string;
  color?: string;
  size?: number;
  selected?: boolean;
  /** URI de foto (local o remota). Si se pasa, muestra la imagen en vez de las iniciales. */
  uri?: string | null;
  /** Imagen empaquetada con la app (`require`). Se usa si no hay `uri`; no admite `crop`. */
  source?: ImageSourcePropType | null;
  crop?: AvatarCrop | null;
  /** Color del anillo exterior. Si no se pasa, el avatar no lleva anillo. */
  ringColor?: string | null;
  testID?: string;
};

export function Avatar({
  label,
  color = colors.accent,
  size = 48,
  selected = false,
  uri = null,
  source = null,
  crop: requestedCrop = null,
  ringColor = null,
  testID,
}: AvatarProps) {
  const [failedUri, setFailedUri] = useState<string | null>(null);
  const [loadedUri, setLoadedUri] = useState<string | null>(null);
  const imageUri = uri && uri !== failedUri ? uri : null;
  const [sourceFailed, setSourceFailed] = useState(false);
  const bundled = !imageUri && source && !sourceFailed ? source : null;
  const crop =
    requestedCrop && isValidAvatarCrop(requestedCrop) ? requestedCrop : null;
  const diameter = crop
    ? (Math.min(crop.width, crop.height) * crop.radius) / 10000
    : 0;
  const imageWidth =
    crop && diameter > 0 ? (size * crop.width) / diameter : size;
  const imageHeight =
    crop && diameter > 0 ? (size * crop.height) / diameter : size;
  return (
    <View
      testID={testID}
      style={[
        styles.base,
        {
          width: size,
          height: size,
          borderRadius: size / 2,
          backgroundColor: color,
          overflow: 'hidden',
        },
        selected ? styles.selected : null,
        ringColor ? {borderWidth: 2, borderColor: ringColor} : null,
      ]}>
      {imageUri ? (
        <>
          {loadedUri === imageUri ? null : (
            <Text variant="button" style={styles.label}>
              {label}
            </Text>
          )}
          <Image
            testID={testID ? `${testID}-image` : undefined}
            source={{uri: imageUri}}
            fadeDuration={0}
            resizeMode={crop ? 'stretch' : 'cover'}
            style={
              crop
                ? {
                    position: 'absolute',
                    width: imageWidth,
                    height: imageHeight,
                    left: size / 2 - (imageWidth * crop.centerX) / 10000,
                    top: size / 2 - (imageHeight * crop.centerY) / 10000,
                  }
                : {
                    position: 'absolute',
                    width: size,
                    height: size,
                    borderRadius: size / 2,
                  }
            }
            accessibilityIgnoresInvertColors
            onLoad={() => setLoadedUri(imageUri)}
            onError={() => setFailedUri(imageUri)}
          />
        </>
      ) : bundled ? (
        <Image
          testID={testID ? `${testID}-image` : undefined}
          source={bundled}
          resizeMode="cover"
          style={{width: size, height: size, borderRadius: size / 2}}
          accessibilityIgnoresInvertColors
          onError={() => setSourceFailed(true)}
        />
      ) : (
        <Text variant="button" style={styles.label}>
          {label}
        </Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  base: {
    alignItems: 'center',
    justifyContent: 'center',
  },
  selected: {
    borderWidth: 2,
    borderColor: colors.textPrimary,
  },
  label: {
    color: colors.textPrimary,
  },
});
