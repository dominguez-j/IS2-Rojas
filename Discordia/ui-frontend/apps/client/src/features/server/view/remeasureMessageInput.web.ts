import type {TextInput} from 'react-native';

import {
  MAX_MESSAGE_INPUT_HEIGHT,
  MIN_MESSAGE_INPUT_HEIGHT,
  resolveMessageInputHeight,
} from './messageInputHeight';

type WebTextArea = {
  style: {height: string};
  scrollHeight: number;
};

/**
 * Re-mide la altura real del contenido del textarea en web.
 *
 * `onContentSizeChange` reporta `scrollHeight`, que nunca baja de la altura
 * actual de la caja: una vez alto, borrar texto no genera evento y el input
 * no se achica. Por eso se baja la caja al mínimo, se lee la altura real y se
 * restaura la visible en la misma tarea (sin pintado intermedio). Devuelve la
 * altura medida, o `null` si el nodo no es un textarea.
 */
export function remeasureMessageInput(input: TextInput | null): number | null {
  const node = input as unknown as WebTextArea | null;
  if (!node?.style || typeof node.scrollHeight !== 'number') {
    return null;
  }

  node.style.height = `${MIN_MESSAGE_INPUT_HEIGHT}px`;
  const measured = node.scrollHeight;
  const resolved = resolveMessageInputHeight(measured);
  node.style.height = `${Math.min(resolved, MAX_MESSAGE_INPUT_HEIGHT)}px`;

  return measured;
}
