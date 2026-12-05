import type {TextInput} from 'react-native';

/**
 * Re-mide la altura real del contenido del input cuando el texto se achica.
 *
 * En native `onContentSizeChange` mide el layout del texto y el encogido llega
 * solo por evento, así que la base no hace nada y devuelve `null`. La
 * variante web (`remeasureMessageInput.web.ts`) sí puede medir el textarea.
 */
export function remeasureMessageInput(_input: TextInput | null): number | null {
  return null;
}
