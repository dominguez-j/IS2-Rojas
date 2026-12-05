import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {TextField} from '../TextField';

jest.mock('../icons/Icon', () => ({Icon: () => null}));

const DIVIDER = '#2A2C36';
const ACCENT = '#2DD4A8';
const DANGER = '#F2495C';

/** Borde del shell que envuelve el TextInput: input → caja → shell. */
function inputBorder(testID: string): string {
  const shell = screen.getByTestId(testID).parent?.parent;
  if (!shell) {
    throw new Error('No se encontró el shell del input');
  }
  return StyleSheet.flatten(shell.props.style).borderColor as string;
}

describe('TextField', () => {
  it('permite reducir el input sin desplazar el ícono de contraseña', async () => {
    await render(
      <TextField
        label="Contraseña"
        placeholder=""
        value=""
        onChangeText={jest.fn()}
        secureTextEntry
        testID="password-input"
      />,
    );

    const input = screen.getByTestId('password-input');
    const style = StyleSheet.flatten(input.props.style);

    expect(style).toEqual(expect.objectContaining({flex: 1, minWidth: 0}));
    expect(
      screen.getByRole('button', {name: 'Mostrar contraseña'}),
    ).toBeOnTheScreen();
  });

  it('muestra el placeholder con elipsis mientras el campo está vacío', async () => {
    const {rerender} = await render(
      <TextField
        label="Email"
        placeholder="tuemail@ejemplo.com"
        value=""
        onChangeText={jest.fn()}
        testID="email-input"
      />,
    );

    const placeholder = screen.getByText('tuemail@ejemplo.com', {
      includeHiddenElements: true,
    });
    expect(placeholder.props.numberOfLines).toBe(1);

    await rerender(
      <TextField
        label="Email"
        placeholder="tuemail@ejemplo.com"
        value="hola@discordia.app"
        onChangeText={jest.fn()}
        testID="email-input"
      />,
    );

    expect(
      screen.queryByText('tuemail@ejemplo.com', {includeHiddenElements: true}),
    ).toBeNull();
  });

  it('limita la escritura y muestra el contador junto al label solo con texto', async () => {
    const {rerender} = await render(
      <TextField
        label="Email"
        placeholder="tuemail@ejemplo.com"
        value=""
        onChangeText={jest.fn()}
        maxLength={40}
        testID="email-input"
      />,
    );

    expect(screen.getByTestId('email-input').props.maxLength).toBe(40);
    expect(screen.queryByTestId('email-input-label-counter')).toBeNull();

    await rerender(
      <TextField
        label="Email"
        placeholder="tuemail@ejemplo.com"
        value="vos@ejemplo.com"
        onChangeText={jest.fn()}
        maxLength={40}
        testID="email-input"
      />,
    );

    expect(screen.getByTestId('email-input-label-counter')).toHaveTextContent(
      '15/40',
    );
  });

  it('corta la contraseña en el límite sin mostrar el contador', async () => {
    await render(
      <TextField
        label="Contraseña"
        placeholder=""
        value="Abcd1234"
        onChangeText={jest.fn()}
        maxLength={64}
        secureTextEntry
        testID="password-input"
      />,
    );

    expect(screen.getByTestId('password-input').props.maxLength).toBe(64);
    // El contador delataría la longitud de la contraseña.
    expect(screen.queryByTestId('password-input-label-counter')).toBeNull();
  });

  it('pinta el borde con foco y lo vuelve a gris al salir del campo', async () => {
    await render(
      <TextField
        label="Nombre"
        placeholder=""
        value=""
        onChangeText={jest.fn()}
        testID="name-input"
      />,
    );

    expect(inputBorder('name-input')).toBe(DIVIDER);

    await fireEvent(screen.getByTestId('name-input'), 'focus');
    expect(inputBorder('name-input')).toBe(ACCENT);

    await fireEvent(screen.getByTestId('name-input'), 'blur');
    expect(inputBorder('name-input')).toBe(DIVIDER);
  });

  it('mantiene el borde de error aunque el campo no tenga foco', async () => {
    await render(
      <TextField
        label="Nombre"
        placeholder=""
        value=""
        onChangeText={jest.fn()}
        error="Campo obligatorio"
        testID="name-input"
      />,
    );

    expect(inputBorder('name-input')).toBe(DANGER);

    await fireEvent(screen.getByTestId('name-input'), 'focus');
    expect(inputBorder('name-input')).toBe(DANGER);

    await fireEvent(screen.getByTestId('name-input'), 'blur');
    expect(inputBorder('name-input')).toBe(DANGER);
  });
});
