import type {TextInput} from 'react-native';

import {
  MAX_MESSAGE_INPUT_HEIGHT,
  MIN_MESSAGE_INPUT_HEIGHT,
} from '../view/messageInputHeight';
import {remeasureMessageInput} from '../view/remeasureMessageInput.web';

function fakeTextArea(scrollHeight: number) {
  return {
    style: {height: '76px'},
    scrollHeight,
  } as unknown as TextInput;
}

describe('remeasureMessageInput (web)', () => {
  it('devuelve null sin un textarea', () => {
    expect(remeasureMessageInput(null)).toBeNull();
    expect(remeasureMessageInput({} as unknown as TextInput)).toBeNull();
    expect(
      remeasureMessageInput({
        style: {},
        scrollHeight: 'x',
      } as unknown as TextInput),
    ).toBeNull();
  });

  it('mide con la caja en mínimo y restaura la altura visible', () => {
    const style = {height: '76px'};
    let heightAtRead: string | undefined;
    const node = {
      style,
      get scrollHeight() {
        heightAtRead = style.height;
        return 60;
      },
    } as unknown as TextInput;

    expect(remeasureMessageInput(node)).toBe(60);
    expect(heightAtRead).toBe(`${MIN_MESSAGE_INPUT_HEIGHT}px`);
    expect((node as unknown as {style: {height: string}}).style.height).toBe(
      '60px',
    );
  });

  it('topa la caja restaurada en el máximo visible', () => {
    const node = fakeTextArea(240);

    expect(remeasureMessageInput(node)).toBe(240);
    expect((node as unknown as {style: {height: string}}).style.height).toBe(
      `${MAX_MESSAGE_INPUT_HEIGHT}px`,
    );
  });

  it('lleva al mínimo el contenido de una línea', () => {
    const node = fakeTextArea(30);

    expect(remeasureMessageInput(node)).toBe(30);
    expect((node as unknown as {style: {height: string}}).style.height).toBe(
      `${MIN_MESSAGE_INPUT_HEIGHT}px`,
    );
  });
});
