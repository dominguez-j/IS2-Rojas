import React from 'react';
import {
  fireEvent,
  render,
  screen,
  userEvent,
} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {SearchField} from '../SearchField';
import {minTouchTarget} from '../../tokens';

// El placeholder se oculta del árbol de accesibilidad (lo anuncia el input
// nativo), así que las queries tienen que incluir elementos ocultos.
const visible = {includeHiddenElements: true} as const;

describe('SearchField', () => {
  it('notifica lo que se escribe para que el caller filtre la lista', async () => {
    const user = userEvent.setup({delay: 0});
    const onChangeText = jest.fn();
    await render(
      <SearchField
        testID="members-search"
        value=""
        onChangeText={onChangeText}
        placeholder="Buscar miembros"
      />,
    );

    await user.type(screen.getByTestId('members-search'), 'v');

    expect(onChangeText).toHaveBeenCalledWith('v');
  });

  it('anuncia el placeholder como etiqueta accesible', async () => {
    await render(
      <SearchField
        value=""
        onChangeText={jest.fn()}
        placeholder="Buscar miembros"
      />,
    );

    expect(screen.getByLabelText('Buscar miembros')).toBeOnTheScreen();
  });

  it('dibuja el placeholder superpuesto solo mientras está vacío', async () => {
    const {rerender} = await render(
      <SearchField
        value=""
        onChangeText={jest.fn()}
        placeholder="Buscar miembros"
      />,
    );

    expect(screen.getByText('Buscar miembros', visible)).toBeTruthy();

    await rerender(
      <SearchField
        value="va"
        onChangeText={jest.fn()}
        placeholder="Buscar miembros"
      />,
    );

    expect(screen.queryByText('Buscar miembros', visible)).toBeNull();
  });

  it('pinta el borde de acento con el foco y lo devuelve al salir', async () => {
    await render(
      <SearchField
        testID="members-search"
        value=""
        onChangeText={jest.fn()}
        placeholder="Buscar miembros"
      />,
    );

    const shell = screen.getByTestId('members-search-shell');
    const borderColor = () => StyleSheet.flatten(shell.props.style).borderColor;

    expect(typeof borderColor()).toBe('string');
    const idleColor = borderColor();

    const input = screen.getByTestId('members-search');
    await fireEvent(input, 'focus');
    const focusedColor = borderColor();
    expect(focusedColor).not.toBe(idleColor);

    await fireEvent(input, 'blur');
    expect(borderColor()).toBe(idleColor);
  });

  it('ocupa el alto táctil entero para que se pueda presionar en mobile', async () => {
    await render(
      <SearchField
        testID="members-search"
        value=""
        onChangeText={jest.fn()}
        placeholder="Buscar miembros"
      />,
    );

    const shell = StyleSheet.flatten(
      screen.getByTestId('members-search-shell').props.style,
    );
    // El shell no suma padding vertical: el input es el que da el alto, así
    // que toda la caja es la superficie pulsable.
    expect(shell.minHeight).toBe(minTouchTarget);
    expect(shell.paddingVertical).toBeUndefined();

    const input = StyleSheet.flatten(
      screen.getByTestId('members-search').props.style,
    );
    expect(input.minHeight).toBe(minTouchTarget);
    expect(input.lineHeight).toBe(minTouchTarget);
    expect(input.textAlignVertical).toBe('center');

    // El placeholder comparte la caja de línea del input: si no, el texto
    // queda pegado al borde superior en vez de centrado.
    const placeholder = StyleSheet.flatten(
      screen.getByText('Buscar miembros', visible).props.style,
    );
    expect(placeholder.lineHeight).toBe(minTouchTarget);
  });
});
