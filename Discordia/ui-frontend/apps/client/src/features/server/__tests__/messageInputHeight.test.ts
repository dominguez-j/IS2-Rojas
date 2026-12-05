import {
  MIN_MESSAGE_INPUT_HEIGHT,
  resolveMessageInputHeight,
} from '../view/messageInputHeight';

describe('resolveMessageInputHeight', () => {
  it('lleva al mínimo el contenido de una línea o vacío', () => {
    expect(resolveMessageInputHeight(0)).toBe(MIN_MESSAGE_INPUT_HEIGHT);
    expect(resolveMessageInputHeight(36)).toBe(MIN_MESSAGE_INPUT_HEIGHT);
  });

  it('tolera el redondeo de Android en una línea', () => {
    expect(resolveMessageInputHeight(40)).toBe(MIN_MESSAGE_INPUT_HEIGHT);
  });

  it('conserva la altura real por encima de una línea', () => {
    expect(resolveMessageInputHeight(41)).toBe(41);
    expect(resolveMessageInputHeight(240)).toBe(240);
  });

  it('redondea hacia arriba las mediciones fraccionarias', () => {
    expect(resolveMessageInputHeight(76.2)).toBe(77);
  });
});
