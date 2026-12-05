import {act, renderHook} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {
  InvalidTwoFactorLoginCodeError,
  TwoFactorLoginExpiredError,
  type TwoFactorLoginRepository,
} from '../model/TwoFactorModel';
import {useTwoFactorLoginViewModel} from '../viewmodel/useTwoFactorLoginViewModel';

async function setup(verify: jest.Mock, onLoggedIn = jest.fn()) {
  const repository: TwoFactorLoginRepository = {verify, cancel: jest.fn()};
  const hook = await renderHook(() => {
    const viewModel = useTwoFactorLoginViewModel({repository, onLoggedIn});
    const {field} = useController({control: viewModel.control, name: 'code'});
    return {...viewModel, field};
  });
  return {...hook, repository, onLoggedIn};
}

type Result = Awaited<ReturnType<typeof setup>>['result'];

async function submitCode(result: Result, code: string) {
  await act(async () => result.current.field.onChange(code));
  await act(async () => result.current.submit());
}

describe('useTwoFactorLoginViewModel', () => {
  it('ingresa con el código de la app', async () => {
    const outcome = {recoveryCodeUsed: false, remainingRecoveryCodes: 10};
    const {result, onLoggedIn} = await setup(
      jest.fn().mockResolvedValue(outcome),
    );

    await submitCode(result, '123456');

    expect(onLoggedIn).toHaveBeenCalledWith(outcome);
  });

  it('no envía un código de recuperación en modo app', async () => {
    const verify = jest.fn();
    const {result} = await setup(verify);

    await submitCode(result, 'k7mq-2xpd');

    expect(verify).not.toHaveBeenCalled();
  });

  it('en modo recuperación acepta el formato xxxx-xxxx', async () => {
    const verify = jest
      .fn()
      .mockResolvedValue({recoveryCodeUsed: true, remainingRecoveryCodes: 9});
    const {result} = await setup(verify);

    await act(async () => result.current.toggleRecoveryCode());
    expect(result.current.useRecoveryCode).toBe(true);
    await submitCode(result, 'k7mq-2xpd');

    expect(verify).toHaveBeenCalledWith('k7mq-2xpd');
  });

  it('muestra el error de código incorrecto y deja reintentar', async () => {
    const {result} = await setup(
      jest.fn().mockRejectedValue(new InvalidTwoFactorLoginCodeError()),
    );

    await submitCode(result, '000000');

    expect(result.current.submitError).toContain('incorrecto');
    expect(result.current.expired).toBe(false);
  });

  it('marca el desafío vencido para volver al login', async () => {
    const {result} = await setup(
      jest.fn().mockRejectedValue(new TwoFactorLoginExpiredError(true)),
    );

    await submitCode(result, '000000');

    expect(result.current.expired).toBe(true);
    expect(result.current.submitError).toContain('Superaste los intentos');
  });

  it('cancelar descarta el login pendiente', async () => {
    const {result, repository} = await setup(jest.fn());

    await act(async () => result.current.cancel());

    expect(repository.cancel).toHaveBeenCalled();
  });
});
