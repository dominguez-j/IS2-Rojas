/** Tope de largo de un mensaje (canal o DM) según el contrato del gateway. */
export const MAX_MESSAGE_LENGTH = 2000;

/**
 * Acota el texto al tope del mensaje.
 *
 * El `maxLength` del `TextInput` corta la escritura, pero los inserts del
 * selector de emojis entran directo por `onChangeText` y quedarían sin límite.
 */
export function clampMessageDraft(text: string): string {
  return text.slice(0, MAX_MESSAGE_LENGTH);
}
