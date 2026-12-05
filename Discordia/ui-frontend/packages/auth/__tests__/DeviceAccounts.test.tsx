import {act, renderHook, waitFor} from '@testing-library/react-native';
import {AuthProvider} from '../src/AuthProvider';
import {useAuth} from '../src/AuthContext';
import type {DeviceInstallation} from '../src/deviceInstallationStorage';
import type {DevicePinStore} from '../src/devicePinStorage';

const accounts = [
  {username: 'ana', sessionState: 'ready'},
  {username: 'bruno', sessionState: 'ready'},
];
const reply = (status: number, body?: unknown) =>
  ({
    ok: status >= 200 && status < 300,
    status,
    text: async () => (body === undefined ? '' : JSON.stringify(body)),
  }) as Response;

async function setup(
  fetchFn: jest.Mock,
  initial: DeviceInstallation,
  web = false,
  devicePinStore?: DevicePinStore,
) {
  const deviceStore = {
    read: jest.fn().mockResolvedValue(initial),
    write: jest.fn().mockResolvedValue(undefined),
  };
  const tokenStore = {
    refreshTokenInCookie: web,
    getAccessToken: () => null,
    getRefreshToken: jest.fn(),
    setTokens: jest.fn(),
    clear: jest.fn(),
  };
  const hook = await renderHook(() => useAuth(), {
    wrapper: ({children}) => (
      <AuthProvider
        accountSwitcherEnabled
        deviceStore={deviceStore}
        devicePinStore={devicePinStore}
        tokenStore={tokenStore}
        fetchFn={fetchFn}>
        {children}
      </AuthProvider>
    ),
  });
  return {...hook, deviceStore, tokenStore};
}

beforeEach(() => {
  process.env.EXPO_PUBLIC_API_URL = 'https://gw.example';
  process.env.EXPO_PUBLIC_AUTH_URL = 'https://frontend.example';
});

it('restores only the saved web account through the cookie without persisting a JWT', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accountLimit: 5, accounts}))
    .mockResolvedValueOnce(
      reply(200, {username: 'ana', accessToken: 'jwt', expiresIn: 900}),
    );
  const {result, tokenStore, deviceStore} = await setup(
    fetchFn,
    {lastUsername: 'ana'},
    true,
  );
  await waitFor(() => expect(result.current.status).toBe('authenticated'));
  expect(result.current.username).toBe('ana');
  expect(result.current.apiClient.getAccessToken()).toBe('jwt');
  expect(fetchFn.mock.calls.map(([url]) => url)).toEqual([
    'https://frontend.example/api/v1/auth/device/accounts',
    'https://frontend.example/api/v1/auth/device/accounts/ana/refresh',
  ]);
  for (const [, init] of fetchFn.mock.calls) {
    expect(init.credentials).toBe('include');
    expect(init.headers).toEqual({'X-Client': 'web'});
  }
  expect(tokenStore.setTokens).not.toHaveBeenCalled();
  expect(deviceStore.write).toHaveBeenCalledWith({lastUsername: 'ana'});
});

it('retains linked accounts when a ready account loses its session during restore', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accountLimit: 5, accounts}))
    .mockResolvedValueOnce(reply(401, {error: 'reauth_required'}));
  const {result, deviceStore} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.sessionExpired).toBe(true));
  expect(result.current.deviceAccounts?.accounts).toEqual([
    {username: 'ana', sessionState: 'reauth_required'},
    accounts[1],
  ]);
  expect(fetchFn.mock.calls[0][1].headers).toEqual({
    'X-Client': 'native',
    'X-Discordia-Device-Session': 'device',
  });
  expect(deviceStore.write).not.toHaveBeenCalled();
});

it.each([
  [401, 'device_session_required', 'missing', true],
  [503, 'device_auth_unavailable', 'unavailable', false],
])(
  'handles %i without creating a replacement implicitly',
  async (status, error, availability, clears) => {
    const fetchFn = jest
      .fn()
      .mockResolvedValue(reply(status as number, {error}));
    const {result, deviceStore} = await setup(fetchFn, {
      credential: 'device',
      lastUsername: 'ana',
    });
    await waitFor(() =>
      expect(result.current.deviceAccounts?.availability).toBe(availability),
    );
    expect(fetchFn).toHaveBeenCalledTimes(1);
    if (clears) expect(deviceStore.write).toHaveBeenCalledWith({});
    else expect(deviceStore.write).not.toHaveBeenCalled();
  },
);

it('creates a native context only on explicit login and sends the opaque credential to GW', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(
      reply(200, {accountLimit: 5, accounts: [], deviceCredential: 'device'}),
    )
    .mockResolvedValueOnce(
      reply(200, {username: 'ana', accessToken: 'jwt', expiresIn: 900}),
    );
  const {result, deviceStore, tokenStore} = await setup(fetchFn, {});
  await waitFor(() => expect(result.current.status).toBe('unauthenticated'));
  expect(fetchFn).not.toHaveBeenCalled();
  await act(async () => {
    await result.current.signIn('email@example.org', 'password');
  });
  expect(result.current.username).toBe('ana');
  expect(fetchFn.mock.calls[0][0]).toBe(
    'https://gw.example/api/v1/auth/device',
  );
  expect(fetchFn.mock.calls[1][1].headers).toMatchObject({
    'X-Client': 'native',
    'X-Discordia-Device-Session': 'device',
  });
  expect(deviceStore.write).toHaveBeenLastCalledWith({
    credential: 'device',
    lastUsername: 'ana',
  });
  expect(tokenStore.getRefreshToken).not.toHaveBeenCalled();
  expect(tokenStore.setTokens).not.toHaveBeenCalled();
});

it('keeps a confirmed list during a transient failure refreshing the selected account', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accountLimit: 5, accounts}))
    .mockResolvedValueOnce(reply(503, {error: 'device_auth_unavailable'}));
  const {result, deviceStore} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() =>
    expect(result.current.deviceAccounts?.availability).toBe('unavailable'),
  );
  expect(result.current.deviceAccounts?.accounts).toEqual(accounts);
  expect(deviceStore.write).not.toHaveBeenCalled();
});

function access(username: string) {
  return reply(200, {username, accessToken: `${username}-jwt`, expiresIn: 900});
}

it('selects a ready account without a password and ignores an earlier selection that resolves later', async () => {
  let resolveBruno!: (response: Response) => void;
  const three = [...accounts, {username: 'carla', sessionState: 'ready'}];
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accounts: three, accountLimit: 5}))
    .mockResolvedValueOnce(access('ana'))
    .mockImplementationOnce(
      () =>
        new Promise(resolve => {
          resolveBruno = resolve;
        }),
    )
    .mockResolvedValueOnce(access('carla'));
  const {result} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.username).toBe('ana'));
  const anaClient = result.current.apiClient;
  await act(async () => {
    const earlier = expect(
      result.current.selectDeviceAccount?.('bruno'),
    ).rejects.toMatchObject({name: 'AbortError'});
    await result.current.selectDeviceAccount?.('carla');
    resolveBruno(access('bruno'));
    await earlier;
  });
  expect(result.current.username).toBe('carla');
  expect(anaClient.getAccessToken()).toBeNull();
  expect(fetchFn.mock.calls.at(-1)?.[0]).toContain('/accounts/carla/refresh');
});

it('keeps A active through a targeted password and two-factor login for B', async () => {
  const list = {
    accountLimit: 5,
    accounts: [
      accounts[0],
      {username: 'bruno', sessionState: 'reauth_required'},
    ],
  };
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, list))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(
      reply(200, {
        twoFactorRequired: true,
        challengeToken: 'challenge',
        expiresIn: 60,
      }),
    )
    .mockResolvedValueOnce(access('bruno'));
  const {result} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.username).toBe('ana'));
  await act(async () => {
    expect(await result.current.selectDeviceAccount?.('bruno')).toBe(
      'reauth-required',
    );
    expect(
      await result.current.signIn('bruno@example.org', 'password', 'bruno'),
    ).toBe('two-factor-required');
  });
  expect(result.current.username).toBe('ana');
  expect(fetchFn.mock.calls[2][0]).toContain(
    '/accounts/login?expectedUsername=bruno',
  );
  await act(async () => {
    await result.current.verifyTwoFactor('123456');
  });
  expect(fetchFn.mock.calls[3][0]).toContain('/accounts/two-factor');
  expect(result.current.username).toBe('bruno');
});

it('does not apply a two-factor response that arrives after cancellation', async () => {
  let resolveCode!: (response: Response) => void;
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accounts, accountLimit: 5}))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(
      reply(200, {
        twoFactorRequired: true,
        challengeToken: 'challenge',
        expiresIn: 60,
      }),
    )
    .mockImplementationOnce(
      () =>
        new Promise(resolve => {
          resolveCode = resolve;
        }),
    );
  const {result} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.username).toBe('ana'));
  await act(async () => {
    await result.current.signIn('bruno', 'password', 'bruno');
  });
  await act(async () => {
    const rejected = expect(
      result.current.verifyTwoFactor('123456'),
    ).rejects.toMatchObject({name: 'AbortError'});
    result.current.cancelTwoFactor();
    resolveCode(access('bruno'));
    await rejected;
  });
  expect(result.current.username).toBe('ana');
  expect(result.current.twoFactorPending).toBe(false);
});

it('keeps associations on failed removal and removes only the confirmed account', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accounts, accountLimit: 5}))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(reply(503, {error: 'device_auth_unavailable'}))
    .mockResolvedValueOnce(reply(204))
    .mockResolvedValueOnce(reply(204));
  const {result} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.username).toBe('ana'));
  await act(async () => {
    await expect(
      result.current.removeDeviceAccount?.('bruno'),
    ).rejects.toMatchObject({code: 'device_auth_unavailable'});
  });
  expect(result.current.deviceAccounts?.accounts).toEqual(accounts);
  await act(async () => {
    await result.current.removeDeviceAccount?.('bruno');
  });
  expect(result.current.username).toBe('ana');
  expect(result.current.deviceAccounts?.accounts).toEqual([accounts[0]]);
  await act(async () => {
    await result.current.removeDeviceAccount?.('ana');
  });
  expect(result.current.status).toBe('unauthenticated');
  expect(result.current.deviceAccounts?.accounts).toEqual([]);
});

it('uses the gateway quota and sends the expected account for Google', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accounts, accountLimit: 5}))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(
      reply(409, {error: 'account_limit_reached', accountLimit: 5}),
    )
    .mockResolvedValueOnce(reply(403, {error: 'account_identity_mismatch'}));
  const {result} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.username).toBe('ana'));
  await act(async () => {
    await expect(
      result.current.signIn('new-user', 'password'),
    ).rejects.toMatchObject({message: expect.stringContaining('5 cuentas')});
    await expect(
      result.current.signInWithGoogle('google-token', 'bruno'),
    ).rejects.toMatchObject({code: 'account_identity_mismatch'});
  });
  expect(fetchFn.mock.calls.at(-1)?.[0]).toContain(
    '/accounts/google?expectedUsername=bruno',
  );
  expect(result.current.username).toBe('ana');
});

it('passes the requested account through PIN and rejects a mismatched response', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accounts, accountLimit: 5}))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(access('bruno'));
  const pins = {
    isSupported: true,
    getCredentials: jest
      .fn()
      .mockResolvedValue({deviceId: 'pin-device', deviceSecret: 'pin-secret'}),
    getOrCreateDeviceId: jest.fn(),
    saveCredentials: jest.fn(),
  };
  const {result} = await setup(
    fetchFn,
    {credential: 'installation', lastUsername: 'ana'},
    false,
    pins,
  );
  await waitFor(() => expect(result.current.username).toBe('ana'));
  await act(async () => {
    await expect(
      result.current.signInWithPin('123456', 'bruno'),
    ).rejects.toMatchObject({code: 'account_identity_mismatch'});
  });
  expect(result.current.username).toBe('ana');
  await act(async () => {
    await result.current.signInWithPin('123456', 'bruno');
  });
  expect(result.current.username).toBe('bruno');
  expect(fetchFn.mock.calls.at(-1)?.[0]).toContain(
    '/accounts/pin?expectedUsername=bruno',
  );
});

it('reports an expired installation distinctly during targeted reauthentication', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(reply(200, {accounts, accountLimit: 5}))
    .mockResolvedValueOnce(access('ana'))
    .mockResolvedValueOnce(reply(401, {error: 'device_session_required'}));
  const {result} = await setup(fetchFn, {
    credential: 'device',
    lastUsername: 'ana',
  });
  await waitFor(() => expect(result.current.username).toBe('ana'));
  await act(async () => {
    await expect(
      result.current.signIn('bruno', 'password', 'bruno'),
    ).rejects.toMatchObject({code: 'device_session_required'});
  });
  expect(result.current.username).toBe('ana');
});
