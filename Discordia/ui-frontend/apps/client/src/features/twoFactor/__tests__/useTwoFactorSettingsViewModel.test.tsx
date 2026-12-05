import {act, renderHook, waitFor} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {
  InvalidSetupCodeError,
  WrongPasswordError,
  type TwoFactorSettingsRepository,
} from '../model/TwoFactorModel';
import {useTwoFactorSettingsViewModel} from '../viewmodel/useTwoFactorSettingsViewModel';

const SETUP = {
  secret: 'JBSWY3DP',
  otpauthUri: 'otpauth://totp/Discordia:nova?secret=JBSWY3DP',
};
const CODES = Array.from(
  {length: 10},
  (_, i) => `code-${String(i).padStart(4, '0')}`,
);

function createRepository(
  enabled: boolean,
): jest.Mocked<TwoFactorSettingsRepository> {
  return {
    getStatus: jest
      .fn()
      .mockResolvedValue({enabled, remainingRecoveryCodes: enabled ? 4 : 0}),
    startSetup: jest.fn().mockResolvedValue(SETUP),
    confirmSetup: jest.fn().mockResolvedValue(CODES),
    regenerateRecoveryCodes: jest.fn().mockResolvedValue(CODES),
    disable: jest.fn().mockResolvedValue(undefined),
  };
}

async function setup(repository: TwoFactorSettingsRepository) {
  const hook = await renderHook(() => {
    const viewModel = useTwoFactorSettingsViewModel({repository});
    const code = useController({
      control: viewModel.confirmControl,
      name: 'code',
    });
    const password = useController({
      control: viewModel.passwordControl,
      name: 'password',
    });
    return {...viewModel, codeField: code.field, passwordField: password.field};
  });
  await waitFor(() => expect(hook.result.current.phase).not.toBe('loading'));
  return hook;
}

describe('useTwoFactorSettingsViewModel', () => {
  it('activa: muestra el QR, confirma y entrega los códigos', async () => {
    const repository = createRepository(false);
    const {result} = await setup(repository);
    expect(result.current.phase).toBe('disabled');

    await act(async () => result.current.startSetup());
    expect(result.current.phase).toBe('setup');
    expect(result.current.setup).toEqual(SETUP);

    await act(async () => result.current.codeField.onChange('123456'));
    await act(async () => result.current.confirmSetup());

    expect(repository.confirmSetup).toHaveBeenCalledWith('123456');
    expect(result.current.phase).toBe('recovery-codes');
    expect(result.current.recoveryCodes).toEqual(CODES);

    await act(async () => result.current.acknowledgeRecoveryCodes());
    expect(result.current.phase).toBe('enabled');
    expect(result.current.status).toEqual({
      enabled: true,
      remainingRecoveryCodes: 10,
    });
    expect(result.current.recoveryCodes).toEqual([]);
  });

  it('un código de activación incorrecto deja seguir intentando', async () => {
    const repository = createRepository(false);
    repository.confirmSetup.mockRejectedValue(new InvalidSetupCodeError());
    const {result} = await setup(repository);
    await act(async () => result.current.startSetup());

    await act(async () => result.current.codeField.onChange('000000'));
    await act(async () => result.current.confirmSetup());

    expect(result.current.phase).toBe('setup');
    expect(result.current.submitError).toContain('no coincide');
  });

  it('desactiva con la contraseña', async () => {
    const repository = createRepository(true);
    const {result} = await setup(repository);
    expect(result.current.phase).toBe('enabled');

    await act(async () => result.current.askPassword('disable'));
    await act(async () => result.current.passwordField.onChange('Abcd1234'));
    await act(async () => result.current.submitPassword());

    expect(repository.disable).toHaveBeenCalledWith('Abcd1234');
    expect(result.current.phase).toBe('disabled');
    expect(result.current.passwordAction).toBeNull();
  });

  it('una contraseña incorrecta no desactiva', async () => {
    const repository = createRepository(true);
    repository.disable.mockRejectedValue(new WrongPasswordError());
    const {result} = await setup(repository);

    await act(async () => result.current.askPassword('disable'));
    await act(async () => result.current.passwordField.onChange('wrong'));
    await act(async () => result.current.submitPassword());

    expect(result.current.phase).toBe('enabled');
    expect(result.current.passwordAction).toBe('disable');
    expect(result.current.submitError).toBe('La contraseña es incorrecta.');
  });

  it('regenera los códigos y los muestra', async () => {
    const repository = createRepository(true);
    const {result} = await setup(repository);

    await act(async () => result.current.askPassword('regenerate'));
    await act(async () => result.current.passwordField.onChange('Abcd1234'));
    await act(async () => result.current.submitPassword());

    expect(repository.regenerateRecoveryCodes).toHaveBeenCalledWith('Abcd1234');
    expect(result.current.phase).toBe('recovery-codes');
    expect(result.current.recoveryCodes).toEqual(CODES);
  });

  it('si no carga el estado permite reintentar', async () => {
    const repository = createRepository(false);
    repository.getStatus.mockRejectedValueOnce(new Error('offline'));
    const {result} = await setup(repository);
    expect(result.current.phase).toBe('load-error');

    await act(async () => result.current.reload());

    await waitFor(() => expect(result.current.phase).toBe('disabled'));
  });
});
