import {Image, type ImageStyle, type StyleProp} from 'react-native';

/**
 * Capibara de Discordia: la marca de la app. Sin `accessibilityLabel` es
 * decorativa, porque casi siempre va al lado de un texto o dentro de un botón
 * que ya la nombra y el lector de pantalla la leería dos veces.
 */
export function DiscordiaMascot({
  size,
  style,
  accessibilityLabel,
  testID,
}: {
  size: number;
  style?: StyleProp<ImageStyle>;
  accessibilityLabel?: string;
  testID?: string;
}) {
  const described = accessibilityLabel !== undefined;
  return (
    <Image
      source={require('../../assets/images/discordia-mascot.png')}
      resizeMode="contain"
      style={[{width: size, height: size}, style]}
      accessible={described}
      accessibilityRole={described ? 'image' : undefined}
      accessibilityLabel={accessibilityLabel}
      importantForAccessibility={described ? 'yes' : 'no-hide-descendants'}
      aria-hidden={!described}
      testID={testID}
    />
  );
}
