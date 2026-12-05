import {act, render} from '@testing-library/react-native';
import {useAuth} from '@discordia/auth';

import HomeRoute from '../home';
import {RealtimeProvider} from '../../shared/realtime/RealtimeProvider';
import {ReactiveMessagingSocket} from '../../shared/realtime/data/ReactiveMessagingSocket';
import {HomeScreen} from '../../features/home/view/HomeScreen';
import type {HomeLocation} from '../../features/home/model/HomeModel';

const mockSetParams = jest.fn();
const mockPush = jest.fn();
let mockParams: Record<string, string | undefined> = {};

jest.mock('expo-router', () => ({
  useRouter: () => ({
    replace: jest.fn(),
    push: mockPush,
    setParams: mockSetParams,
  }),
  useLocalSearchParams: () => mockParams,
}));
jest.mock('@discordia/auth', () => ({
  useAuth: jest.fn(),
  tokenStorage: {getAccessToken: () => null},
}));
jest.mock('../../features/home/view/HomeScreen', () => ({
  HomeScreen: jest.fn(() => null),
}));
jest.mock('../../features/voice/data/LiveKitVoiceConnection', () => ({
  LiveKitVoiceConnection: jest.fn(),
}));

type HomeScreenProps = {
  initialLocation?: HomeLocation;
  onOpenAccountSwitcher?: () => void;
  onLocationChange: (location: HomeLocation) => void;
};

async function renderHome(enableSwitcher = false) {
  (useAuth as jest.Mock).mockReturnValue({
    apiClient: {refreshSession: jest.fn()},
    signOut: jest.fn(),
    username: null,
    devicePinSupported: false,
    deviceAccounts: enableSwitcher
      ? {accounts: [], accountLimit: 5, availability: 'ready'}
      : undefined,
  });
  const createRuntime = () =>
    new ReactiveMessagingSocket({
      getAccessToken: () => null,
      refreshSession: async () => undefined,
    });
  await render(
    <RealtimeProvider createRuntime={createRuntime}>
      <HomeRoute />
    </RealtimeProvider>,
  );
  const calls = (HomeScreen as jest.Mock).mock.calls;
  return calls[calls.length - 1][0] as HomeScreenProps;
}

describe('home · ubicación en la URL', () => {
  const previousApiUrl = process.env.EXPO_PUBLIC_API_URL;

  beforeEach(() => {
    process.env.EXPO_PUBLIC_API_URL = 'https://gateway.example';
    mockSetParams.mockReset();
    mockPush.mockReset();
    (HomeScreen as jest.Mock).mockClear();
  });

  afterAll(() => {
    if (previousApiUrl === undefined) delete process.env.EXPO_PUBLIC_API_URL;
    else process.env.EXPO_PUBLIC_API_URL = previousApiUrl;
  });

  it.each([
    {conversationId: 'dm-ana'},
    {serverId: 'server-ana', channelId: 'channel-ana'},
  ])(
    'opens the selector without carrying account-specific location parameters',
    async location => {
      mockParams = location;
      const props = await renderHome(true);
      props.onOpenAccountSwitcher?.();
      expect(mockPush).toHaveBeenCalledWith('/accounts');
    },
  );

  it('pasa al home la ubicación que trae la URL al refrescar', async () => {
    mockParams = {serverId: 'dv', channelId: 'general'};

    const props = await renderHome();

    expect(props.initialLocation).toEqual({
      serverId: 'dv',
      channelId: 'general',
    });
  });

  it('refleja la ubicación en la URL y limpia los parámetros de un solo uso', async () => {
    mockParams = {selectServerId: 'dv', refreshToken: 't1'};

    const props = await renderHome();
    await act(async () => {
      props.onLocationChange({conversationId: 'conv-1'});
    });

    expect(mockSetParams).toHaveBeenCalledWith({
      serverId: undefined,
      channelId: undefined,
      conversationId: 'conv-1',
      selectServerId: undefined,
      refreshToken: undefined,
    });
  });
});
