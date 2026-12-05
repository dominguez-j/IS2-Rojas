import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';

import {EmojiMenuContent} from '../EmojiMenuContent';

describe('EmojiMenuContent', () => {
  it('muestra el buscador y las categorías sin enfocar por defecto', async () => {
    await render(<EmojiMenuContent onSelect={jest.fn()} />);

    expect(screen.getByTestId('emoji-search-input')).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Categoría Animales y naturaleza'}),
    ).toBeOnTheScreen();
  });

  it('filtra por búsqueda y notifica la selección sin cerrar', async () => {
    const onSelect = jest.fn();
    await render(<EmojiMenuContent onSelect={onSelect} />);

    const input = screen.getByTestId('emoji-search-input');
    await fireEvent.changeText(input, 'zzz-sin-resultado');

    expect(screen.getByText('No se encontraron emojis')).toBeOnTheScreen();

    await fireEvent.changeText(input, 'fuego');
    const fire = screen.getByRole('button', {name: 'Emoji 🔥'});
    await fireEvent.press(fire);

    expect(onSelect).toHaveBeenCalledWith('🔥');
    expect(screen.getByTestId('emoji-menu')).toBeOnTheScreen();
  });

  it('suma los emojis con imagen en su pestaña y en la búsqueda, y entrega su valor', async () => {
    const onSelect = jest.fn();
    const party = {
      id: 'e-1',
      name: 'party_parrot',
      imageUrl: 'https://cdn/p.png',
      value: '<:party_parrot:e-1>',
    };
    await render(
      <EmojiMenuContent onSelect={onSelect} customEmojis={[party]} />,
    );

    expect(
      screen.queryByRole('button', {name: 'Emoji :party_parrot:'}),
    ).toBeNull();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Categoría Emojis del servidor'}),
    );
    await fireEvent.press(
      screen.getByRole('button', {name: 'Emoji :party_parrot:'}),
    );
    expect(onSelect).toHaveBeenCalledWith('<:party_parrot:e-1>');

    await fireEvent.changeText(
      screen.getByTestId('emoji-search-input'),
      'parrot',
    );
    expect(
      screen.getByRole('button', {name: 'Emoji :party_parrot:'}),
    ).toBeOnTheScreen();
  });

  it('no muestra la pestaña del servidor si no hay emojis con imagen', async () => {
    await render(<EmojiMenuContent onSelect={jest.fn()} />);

    expect(
      screen.queryByRole('button', {name: 'Categoría Emojis del servidor'}),
    ).toBeNull();
  });

  it('muestra el emoji y su nombre al pasar el mouse cuando hay vista previa', async () => {
    await render(<EmojiMenuContent onSelect={jest.fn()} showPreview />);

    await fireEvent(screen.getByRole('button', {name: 'Emoji 😀'}), 'hoverIn');

    expect(screen.getByText(':grinning:')).toBeOnTheScreen();
  });

  it('sin vista previa (pantallas táctiles) no muestra la franja', async () => {
    await render(<EmojiMenuContent onSelect={jest.fn()} />);

    expect(screen.queryByTestId('emoji-preview')).toBeNull();
  });

  it('en un servidor sin emojis propios muestra la pestaña y lo avisa', async () => {
    await render(<EmojiMenuContent onSelect={jest.fn()} customEmojis={[]} />);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Categoría Emojis del servidor'}),
    );

    expect(screen.getByTestId('emoji-server-empty')).toBeOnTheScreen();
  });
});
