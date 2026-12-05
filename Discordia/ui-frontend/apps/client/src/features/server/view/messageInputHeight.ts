export const MIN_MESSAGE_INPUT_HEIGHT = 36;
export const MAX_MESSAGE_INPUT_HEIGHT = 120;
// Android redondea la medición con las métricas de la fuente: un contenido de
// una línea puede reportar algunos píxeles más que MIN_MESSAGE_INPUT_HEIGHT.
const SINGLE_LINE_TOLERANCE = 4;

/**
 * Normaliza la altura medida por el sistema antes de guardarla.
 *
 * No puede depender de estilos que cambien con la altura: en Android
 * `contentSize` se calcula como `compoundPadding + layout.height`, así que si
 * el padding cambiara al crecer, cambiaría la medición, que cambiaría el
 * padding otra vez y el input quedaría en bucle (el placeholder tiembla). El
 * estilo del input es siempre el mismo; solo crece la caja.
 *
 * El tope máximo no se aplica acá sino al dibujar (`visibleInputHeight`): el
 * estado tiene que conservar la altura real del contenido para saber cuándo
 * habilitar el scroll.
 */
export function resolveMessageInputHeight(contentHeight: number) {
  if (contentHeight <= MIN_MESSAGE_INPUT_HEIGHT + SINGLE_LINE_TOLERANCE) {
    return MIN_MESSAGE_INPUT_HEIGHT;
  }

  return Math.ceil(contentHeight);
}
