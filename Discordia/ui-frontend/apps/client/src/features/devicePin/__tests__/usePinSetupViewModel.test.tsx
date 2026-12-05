import {act, renderHook} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {
  PinInvalidTwoFactorCodeError,
  PinRequiresPasswordError,
  PinWrongPasswordError,
  TwoFactorCodeRequiredError,
  type PinSetupRepository,
} from '../model/DevicePinModel';
import {usePinSetupViewModel} from '../viewmodel/usePinSetupViewModel';

function createRepository(): jest.Mocked<PinSetupRepository> {
  return {configurePin: jest.fn().mockResolvedValue(undefined)};
}

async function setup(repository: PinSetupRepository) {
  const onConfigured = jest.fn();
  const hook = await renderHook(() => {
    const viewModel = usePinSetupViewModel({repository, onConfigured});
    const fields = {
      pin: useController({control: viewModel.control, name: 'pin'}),
      confirmPin: useController({
        control: viewModel.control,
        name: 'confirmPin',
      }),
      password: useController({control: viewModel.control, name: 'password'}),
      twoFactorCode: useController({
        control: viewModel.control,
        name: 'twoFactorCode',
      }),
    };
    return {viewModel, fields};
  });
  return {...hook, onConfigured};
}

type Result = Awaited<ReturnType<typeof setup>>['result'];

async function fill(
  result: Result,
  values: Partial<Record<keyof Result['current']['fields'], string>>,
) {
  for (const [name, value] of Object.entries(values)) {
    await act(async () =>
      result.current.fields[
        name as keyof Result['current']['fields']
      ].field.onChange(value),
    );
  }
}

const VALID = {pin: '482915', confirmPin: '482915', password: 'Password123'};

describe('usePinSetupViewModel', () => {
  it('configura el PIN con la contraseña actual', async () => {
    const repository = createRepository();
    const {result, onConfigured} = await setup(repository);
    await fill(result, VALID);

    await act(async () => result.current.viewModel.submit());

    expect(repository.configurePin).toHaveBeenCalledWith({
      pin: '482915',
      password: 'Password123',
      twoFactorCode: undefined,
    });
    expect(onConfigured).toHaveBeenCalled();
  });

  it('si la cuenta tiene 2FA pide el código y lo manda en el reintento', async () => {
    const repository = createRepository();
    repository.configurePin
      .mockRejectedValueOnce(new TwoFactorCodeRequiredError())
      .mockResolvedValue(undefined);
    const {result, onConfigured} = await setup(repository);
    await fill(result, VALID);

    await act(async () => result.current.viewModel.submit());

    expect(result.current.viewModel.needsTwoFactorCode).toBe(true);
    expect(onConfigured).not.toHaveBeenCalled();
    expect(result.current.viewModel.submitError).toBeNull();

    await act(async () => result.current.viewModel.submit());
    expect(repository.configurePin).toHaveBeenCalledTimes(1);

    await fill(result, {twoFactorCode: ' 123456 '});
    await act(async () => result.current.viewModel.submit());

    expect(repository.configurePin).toHaveBeenLastCalledWith({
      pin: '482915',
      password: 'Password123',
      twoFactorCode: '123456',
    });
    expect(onConfigured).toHaveBeenCalled();
  });

  it.each([
    ['la contraseña', new PinWrongPasswordError()],
    ['el código', new PinInvalidTwoFactorCodeError()],
  ])('marca en el campo %s incorrecto, sin cartel', async (_field, error) => {
    const repository = createRepository();
    repository.configurePin.mockRejectedValue(error);
    const {result, onConfigured} = await setup(repository);
    await fill(result, VALID);

    await act(async () => result.current.viewModel.submit());

    expect(result.current.viewModel.submitError).toBeNull();
    expect(onConfigured).not.toHaveBeenCalled();
  });

  it('a una cuenta de Google le explica por qué no puede usar PIN', async () => {
    const repository = createRepository();
    repository.configurePin.mockRejectedValue(new PinRequiresPasswordError());
    const {result} = await setup(repository);
    await fill(result, VALID);

    await act(async () => result.current.viewModel.submit());

    expect(result.current.viewModel.submitError).toBe(
      'Tu cuenta ingresa con Google y no tiene contraseña, así que no puede usar PIN.',
    );
  });
});
