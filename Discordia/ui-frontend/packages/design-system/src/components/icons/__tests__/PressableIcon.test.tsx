import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {minTouchTarget} from '../../../tokens';
import {PressableIcon} from '../PressableIcon';

jest.mock('../Icon', () => ({Icon: () => null}));

const baseProps = {
  mainName: 'eye' as const,
  altName: 'eyeSlashed' as const,
  mainTitle: 'Mostrar contraseña',
  altTitle: 'Ocultar contraseña',
  disabled: false,
};

describe('PressableIcon', () => {
  it('expone el estado y el nombre de la acción actual al cambiar toggle', async () => {
    const {rerender} = await render(
      <PressableIcon {...baseProps} toggle={false} />,
    );

    expect(
      screen.getByRole('button', {name: 'Mostrar contraseña'}).props
        .accessibilityState,
    ).toEqual({disabled: false});

    await rerender(<PressableIcon {...baseProps} toggle />);

    expect(
      screen.getByRole('button', {name: 'Ocultar contraseña'}),
    ).toBeOnTheScreen();
    expect(
      screen.queryByRole('button', {name: 'Mostrar contraseña'}),
    ).toBeNull();
  });

  it('ejecuta onPress solo cuando está habilitado', async () => {
    const onPress = jest.fn();
    const {rerender} = await render(
      <PressableIcon {...baseProps} toggle={false} onPress={onPress} />,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Mostrar contraseña'}),
    );
    expect(onPress).toHaveBeenCalledTimes(1);

    await rerender(
      <PressableIcon
        {...baseProps}
        toggle={false}
        disabled
        onPress={onPress}
      />,
    );
    expect(
      screen.getByRole('button', {name: 'Mostrar contraseña'}).props
        .accessibilityState,
    ).toEqual({disabled: true});
    await fireEvent.press(
      screen.getByRole('button', {name: 'Mostrar contraseña'}),
    );
    expect(onPress).toHaveBeenCalledTimes(1);
  });

  it('conserva el tamaño táctil cuando el campo se contrae', async () => {
    await render(<PressableIcon {...baseProps} toggle={false} />);

    const style = StyleSheet.flatten(screen.getByRole('button').props.style);
    expect(style).toEqual(
      expect.objectContaining({
        width: minTouchTarget,
        height: minTouchTarget,
        flexShrink: 0,
      }),
    );
  });
});
