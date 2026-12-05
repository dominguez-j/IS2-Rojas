import {renderHook} from '@testing-library/react-native';
import type {AuthStatus} from '@discordia/auth';

import {useSignInSound} from '../useSignInSound';
import {useUiSound} from '../useUiSound';

jest.mock('../useUiSound', () => ({useUiSound: jest.fn()}));

const play = jest.fn();

beforeEach(() => {
  play.mockClear();
  jest.mocked(useUiSound).mockReturnValue(play);
});

async function renderWithStatus(initial: AuthStatus) {
  return renderHook(
    ({status}: {status: AuthStatus}) => useSignInSound(status),
    {initialProps: {status: initial}},
  );
}

describe('useSignInSound', () => {
  it('suena al iniciar sesión', async () => {
    const hook = await renderWithStatus('unauthenticated');

    await hook.rerender({status: 'authenticated'});

    expect(useUiSound).toHaveBeenCalledWith('signIn');
    expect(play).toHaveBeenCalledTimes(1);
  });

  it('no suena al abrir la app con una sesión guardada', async () => {
    const hook = await renderWithStatus('loading');

    await hook.rerender({status: 'authenticated'});

    expect(play).not.toHaveBeenCalled();
  });

  it('no suena en welcome ni al cerrar sesión', async () => {
    const hook = await renderWithStatus('loading');

    await hook.rerender({status: 'unauthenticated'});
    expect(play).not.toHaveBeenCalled();

    await hook.rerender({status: 'authenticated'});
    await hook.rerender({status: 'unauthenticated'});
    expect(play).toHaveBeenCalledTimes(1);
  });

  it('vuelve a sonar en un nuevo inicio de sesión', async () => {
    const hook = await renderWithStatus('unauthenticated');

    await hook.rerender({status: 'authenticated'});
    await hook.rerender({status: 'unauthenticated'});
    await hook.rerender({status: 'authenticated'});

    expect(play).toHaveBeenCalledTimes(2);
  });
});
