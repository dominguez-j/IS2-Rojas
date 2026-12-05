import {fireEvent, render, screen} from '@testing-library/react-native';

import {ModalBackdrop} from '../overlay/ModalBackdrop';

describe('ModalBackdrop', () => {
  it('aplica blur de forma predeterminada y permite cerrarlo al tocar afuera', async () => {
    const onPress = jest.fn();
    await render(
      <ModalBackdrop
        accessibilityLabel="Cerrar modal"
        onPress={onPress}
        testID="modal-backdrop"
      />,
    );

    expect(screen.getByTestId('modal-backdrop-blur')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('modal-backdrop'));
    expect(onPress).toHaveBeenCalledTimes(1);
  });

  it('permite desactivar el blur sin quitar el fondo oscurecido', async () => {
    await render(
      <ModalBackdrop
        accessibilityLabel="Cerrar modal"
        blurred={false}
        onPress={jest.fn()}
        testID="modal-backdrop"
      />,
    );

    expect(screen.queryByTestId('modal-backdrop-blur')).toBeNull();
    expect(screen.getByTestId('modal-backdrop')).toBeOnTheScreen();
  });
});
