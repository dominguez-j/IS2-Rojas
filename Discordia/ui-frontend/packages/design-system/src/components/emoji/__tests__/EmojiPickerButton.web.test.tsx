import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {EmojiPickerButton} from '../EmojiPickerButton.web';

describe('EmojiPickerButton web', () => {
  it('abre un popup encima del botón sin oscurecer la ventana', async () => {
    await render(<EmojiPickerButton onSelect={jest.fn()} />);

    await fireEvent.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    expect(screen.getByTestId('emoji-popover')).toBeOnTheScreen();
    expect(screen.getByTestId('emoji-popover-backdrop')).toBeOnTheScreen();
    expect(screen.getByTestId('emoji-search-shell')).toBeOnTheScreen();
    expect(screen.queryByTestId('emoji-sheet-backdrop')).toBeNull();
    expect(
      StyleSheet.flatten(screen.getByTestId('emoji-popup-panel').props.style),
    ).toMatchObject({transform: [{translateY: -8}]});
    expect(
      screen.getByTestId('emoji-popover-backdrop').props.style.backgroundColor,
    ).toBeUndefined();
  });
});
