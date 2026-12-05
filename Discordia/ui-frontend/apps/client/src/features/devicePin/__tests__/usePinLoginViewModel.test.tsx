import {act, renderHook} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {InvalidPinError, PinBlockedError} from '../model/DevicePinModel';
import {usePinLoginViewModel} from '../viewmodel/usePinLoginViewModel';

function setup(loginWithPin: jest.Mock, onLoggedIn = jest.fn()) {
  return renderHook(() => {
    const viewModel = usePinLoginViewModel({
      repository: {loginWithPin},
      onLoggedIn,
    });
    const {field} = useController({control: viewModel.control, name: 'pin'});
    return {...viewModel, field};
  });
}

async function submitPin(
  result: Awaited<ReturnType<typeof setup>>['result'],
  pin: string,
) {
  await act(async () => result.current.field.onChange(pin));
  await act(async () => result.current.submit());
}

describe('usePinLoginViewModel', () => {
  it('ingresa con un PIN válido', async () => {
    const loginWithPin = jest.fn().mockResolvedValue(undefined);
    const onLoggedIn = jest.fn();
    const {result} = await setup(loginWithPin, onLoggedIn);

    await submitPin(result, '482915');

    expect(loginWithPin).toHaveBeenCalledWith('482915');
    expect(onLoggedIn).toHaveBeenCalled();
  });

  it('muestra el error de PIN incorrecto sin bloquear', async () => {
    const {result} = await setup(
      jest.fn().mockRejectedValue(new InvalidPinError()),
    );

    await submitPin(result, '000000');

    expect(result.current.submitError).toBe('El PIN es incorrecto.');
    expect(result.current.blocked).toBe(false);
  });

  it('marca el bloqueo para volver al login con contraseña', async () => {
    const {result} = await setup(
      jest.fn().mockRejectedValue(new PinBlockedError()),
    );

    await submitPin(result, '000000');

    expect(result.current.blocked).toBe(true);
    expect(result.current.submitError).toContain('email y contraseña');
  });
});
