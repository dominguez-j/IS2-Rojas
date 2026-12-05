import type {ImageStyle} from 'react-native';

/**
 * Una imagen dentro de un `Text` apoya su borde inferior en la línea base de la letra, así que
 * un emoji más alto que la letra sobresale hacia arriba. En Android/iOS no hay `verticalAlign`
 * para imágenes en línea: se baja una cuarta parte de su alto para centrarla con el texto.
 */
export function inlineEmojiAlign(size: number): ImageStyle {
  return {transform: [{translateY: size * 0.25}]};
}
