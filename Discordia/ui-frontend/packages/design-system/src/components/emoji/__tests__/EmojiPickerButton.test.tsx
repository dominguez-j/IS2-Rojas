import React from 'react';
import {Keyboard} from 'react-native';
import {fireEvent, render, screen} from '@testing-library/react-native';

import {EmojiPickerButton} from '../EmojiPickerButtonBase';

describe('EmojiPickerButton', () => {
  it('cierra el menú al tocar afuera y lo mantiene abierto al interactuar dentro', async () => {
    const onOpenChange = jest.fn();
    await render(
      <EmojiPickerButton
        onSelect={jest.fn()}
        onOpenChange={onOpenChange}
        presentation="popover"
      />,
    );

    await fireEvent.press(screen.getByRole('button', {name: 'Insertar emoji'}));
    await fireEvent.press(
      screen.getByRole('button', {name: 'Categoría Animales y naturaleza'}),
    );
    expect(screen.getByTestId('emoji-search-shell')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('emoji-popover-backdrop'));

    expect(screen.queryByTestId('emoji-search-shell')).toBeNull();
    expect(onOpenChange).toHaveBeenNthCalledWith(1, true);
    expect(onOpenChange).toHaveBeenNthCalledWith(2, false);
  });

  it('resalta el borde del buscador con el color de acento al enfocarlo', async () => {
    await render(<EmojiPickerButton onSelect={jest.fn()} />);

    await fireEvent.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    const shell = screen.getByTestId('emoji-search-shell');
    const input = screen.getByTestId('emoji-search-input');
    expect(shell.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 1,
          borderColor: '#2A2C36',
        }),
      ]),
    );
    expect(input.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 0,
          borderColor: 'transparent',
        }),
        expect.objectContaining({
          outlineStyle: 'none',
        }),
      ]),
    );

    await fireEvent(input, 'focus');

    expect(shell.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#2DD4A8'}),
      ]),
    );
  });

  it('en bottomSheet abre un panel inferior y lo cierra desde el backdrop', async () => {
    const onOpenChange = jest.fn();
    await render(
      <EmojiPickerButton
        onSelect={jest.fn()}
        onOpenChange={onOpenChange}
        presentation="bottomSheet"
      />,
    );

    await fireEvent.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    expect(screen.getByTestId('emoji-sheet-backdrop')).toBeOnTheScreen();
    expect(screen.getByTestId('emoji-search-shell')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('emoji-sheet-backdrop'));

    expect(screen.queryByTestId('emoji-search-shell')).toBeNull();
    expect(onOpenChange).toHaveBeenNthCalledWith(1, true);
    expect(onOpenChange).toHaveBeenNthCalledWith(2, false);
  });

  it('en inline solo alterna el estado y delega el panel al caller', async () => {
    const onOpenChange = jest.fn();
    await render(
      <EmojiPickerButton
        onSelect={jest.fn()}
        onOpenChange={onOpenChange}
        presentation="inline"
      />,
    );

    await fireEvent.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    expect(onOpenChange).toHaveBeenCalledWith(true);
    expect(screen.queryByTestId('emoji-menu')).toBeNull();
    expect(screen.queryByTestId('emoji-popover-backdrop')).toBeNull();
    expect(screen.queryByTestId('emoji-sheet-backdrop')).toBeNull();
  });

  it('descarta el teclado del sistema al abrir el panel en mobile', async () => {
    const dismiss = jest
      .spyOn(Keyboard, 'dismiss')
      .mockImplementation(() => {});

    try {
      await render(
        <EmojiPickerButton onSelect={jest.fn()} presentation="bottomSheet" />,
      );

      await fireEvent.press(
        screen.getByRole('button', {name: 'Insertar emoji'}),
      );

      expect(dismiss).toHaveBeenCalledTimes(1);
    } finally {
      dismiss.mockRestore();
    }
  });
});
