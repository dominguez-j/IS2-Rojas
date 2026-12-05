import {act, renderHook, waitFor} from '@testing-library/react-native';
import {useAuth} from '@discordia/auth';

import {
  isPromptSnoozed,
  readWebPushPause,
  setWebPushPause,
  snoozePrompt,
  supportsWebPush,
  syncWebPushInstallation,
} from '../data/webPushRegistration.web';
import {usePushRegistration} from '../viewmodel/usePushRegistration.web';

jest.mock('@discordia/auth', () => ({useAuth: jest.fn()}));
jest.mock('@discordia/config', () => ({
  getWebPushConfig: () => ({enabled: true, publicKey: 'public-key'}),
}));
jest.mock('../data/webPushRegistration.web', () => ({
  readWebPushPause: jest.fn(),
  setWebPushPause: jest.fn(),
  isPromptSnoozed: jest.fn(() => false),
  snoozePrompt: jest.fn(),
  supportsWebPush: jest.fn(() => true),
  syncWebPushInstallation: jest.fn(),
}));

const sync = jest.mocked(syncWebPushInstallation);
const apiClient = {onSessionRefreshed: jest.fn(() => jest.fn())};

function signedIn(username: string | null = 'ana', status = 'authenticated') {
  jest
    .mocked(useAuth)
    .mockReturnValue({status, username, apiClient} as unknown as ReturnType<
      typeof useAuth
    >);
}

beforeEach(() => {
  jest.clearAllMocks();
  jest.mocked(supportsWebPush).mockReturnValue(true);
  jest.mocked(isPromptSnoozed).mockReturnValue(false);
  jest.mocked(readWebPushPause).mockResolvedValue(false);
  jest.mocked(setWebPushPause).mockResolvedValue(undefined);
  signedIn();
});

describe('usePushRegistration (web)', () => {
  it('sin sesión o sin soporte no intenta registrar', async () => {
    signedIn(null, 'unauthenticated');
    const {result} = await renderHook(() => usePushRegistration());
    expect(result.current.status).toBe('unsupported');

    signedIn();
    jest.mocked(supportsWebPush).mockReturnValue(false);
    const unsupported = await renderHook(() => usePushRegistration());
    expect(unsupported.result.current.status).toBe('unsupported');
    expect(sync).not.toHaveBeenCalled();
  });

  it('al restaurar la sesión renueva sin pedir permiso', async () => {
    sync.mockResolvedValue('enabled');

    const {result} = await renderHook(() => usePushRegistration());

    await waitFor(() => expect(result.current.status).toBe('enabled'));
    expect(sync).toHaveBeenCalledWith(
      apiClient,
      'ana',
      'public-key',
      expect.any(AbortSignal),
      false,
      true,
    );
  });

  it('ofrece activarlas salvo que el usuario haya elegido "Ahora no"', async () => {
    sync.mockResolvedValue('prompt');
    const {result} = await renderHook(() => usePushRegistration());
    await waitFor(() => expect(result.current.status).toBe('prompt'));

    jest.mocked(isPromptSnoozed).mockReturnValue(true);
    const snoozed = await renderHook(() => usePushRegistration());
    await waitFor(() =>
      expect(snoozed.result.current.status).toBe('dismissed'),
    );
  });

  it('activar pide el permiso y "Ahora no" lo pospone', async () => {
    sync.mockResolvedValueOnce('prompt').mockResolvedValueOnce('enabled');
    const {result} = await renderHook(() => usePushRegistration());
    await waitFor(() => expect(result.current.status).toBe('prompt'));

    await act(async () => result.current.dismiss());
    expect(snoozePrompt).toHaveBeenCalledWith('ana');
    expect(result.current.status).toBe('dismissed');

    await act(async () => result.current.enable());
    expect(sync).toHaveBeenLastCalledWith(
      apiClient,
      'ana',
      'public-key',
      expect.any(AbortSignal),
      true,
    );
    expect(result.current.status).toBe('enabled');
  });

  it('un error de registro se informa y cerrarlo no lo pospone', async () => {
    sync.mockRejectedValue(new Error('NS caído'));
    const {result} = await renderHook(() => usePushRegistration());
    await waitFor(() => expect(result.current.status).toBe('error'));

    await act(async () => result.current.dismiss());

    expect(result.current.status).toBe('dismissed');
    expect(snoozePrompt).not.toHaveBeenCalled();
  });
});

it('expone la pausa confirmada en sesión única y permite cambiarla', async () => {
  sync.mockResolvedValue('enabled');
  const {result} = await renderHook(() => usePushRegistration());
  await waitFor(() => expect(result.current.pauseSettings?.paused).toBe(false));

  await act(async () => result.current.pauseSettings?.setPaused(true));
  expect(setWebPushPause).toHaveBeenCalledWith(
    apiClient,
    'ana',
    true,
    expect.any(AbortSignal),
  );
  expect(result.current.pauseSettings?.paused).toBe(true);

  await act(async () => result.current.pauseSettings?.setPaused(false));
  expect(result.current.pauseSettings?.paused).toBe(false);
  expect(sync).toHaveBeenLastCalledWith(
    apiClient,
    'ana',
    'public-key',
    expect.any(AbortSignal),
    false,
    true,
  );
});

it('conserva el estado de pausa confirmado si la escritura falla', async () => {
  sync.mockResolvedValue('enabled');
  jest.mocked(setWebPushPause).mockRejectedValueOnce(new Error('NS'));
  const {result} = await renderHook(() => usePushRegistration());
  await waitFor(() => expect(result.current.pauseSettings?.paused).toBe(false));

  await act(async () => {
    await expect(result.current.pauseSettings?.setPaused(true)).rejects.toThrow(
      'NS',
    );
  });
  expect(result.current.pauseSettings).toMatchObject({
    paused: false,
    busy: false,
  });
});

it('ignora una confirmación de pausa que llega tras cambiar de cuenta', async () => {
  sync.mockResolvedValue('enabled');
  let finish!: () => void;
  jest.mocked(setWebPushPause).mockImplementationOnce(
    () =>
      new Promise<void>(resolve => {
        finish = resolve;
      }),
  );
  const {result, rerender} = await renderHook(() => usePushRegistration());
  await waitFor(() => expect(result.current.pauseSettings?.paused).toBe(false));

  let pending!: Promise<void>;
  await act(async () => {
    pending = result.current.pauseSettings!.setPaused(true);
  });
  expect(result.current.pauseSettings?.busy).toBe(true);
  signedIn('bruno');
  await rerender(undefined);
  await waitFor(() => expect(result.current.status).toBe('enabled'));

  await act(async () => {
    finish();
    await pending;
  });
  expect(result.current.pauseSettings).toMatchObject({
    paused: false,
    busy: false,
  });
});
