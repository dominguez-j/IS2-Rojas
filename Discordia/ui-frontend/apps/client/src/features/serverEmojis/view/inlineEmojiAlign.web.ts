import type {ImageStyle} from 'react-native';

/**
 * En web la imagen dentro de un `Text` es un elemento `inline-flex`: `vertical-align: middle`
 * la centra con la letra. El tipo de `ImageStyle` no la incluye, pero react-native-web la pasa
 * al CSS tal cual.
 */
export function inlineEmojiAlign(_size: number): ImageStyle {
  return {verticalAlign: 'middle'} as ImageStyle;
}
