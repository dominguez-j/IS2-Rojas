import {act, render, waitFor} from '@testing-library/react-native';
import {useAuth} from '@discordia/auth';

import HomeRoute from '../home';
import {RealtimeProvider} from '../../shared/realtime/RealtimeProvider';
import {ReactiveMessagingSocket} from '../../shared/realtime/data/ReactiveMessagingSocket';
import {HomeScreen} from '../../features/home/view/HomeScreen';

const mockReplace = jest.fn();

jest.mock('expo-router', () => ({
  useRouter: () => ({replace: mockReplace, push: jest.fn()}),
  useLocalSearchParams: () => ({}),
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

it('redirige a login aunque falle el cierre de sesión', async () => {
  const previousApiUrl = process.env.EXPO_PUBLIC_API_URL;
  process.env.EXPO_PUBLIC_API_URL = 'https://gateway.example';
  const signOut = jest.fn().mockRejectedValue(new Error('sin red'));
  (useAuth as jest.Mock).mockReturnValue({
    apiClient: {refreshSession: jest.fn()},
    signOut,
    username: null,
    devicePinSupported: false,
  });
  try {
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
    const screenProps = (HomeScreen as jest.Mock).mock.calls[0][0] as {
      onLogout: () => void;
    };
    await act(async () => {
      screenProps.onLogout();
    });
    await waitFor(() => expect(mockReplace).toHaveBeenCalledWith('/login'));
    expect(signOut).toHaveBeenCalledTimes(1);
  } finally {
    if (previousApiUrl === undefined) delete process.env.EXPO_PUBLIC_API_URL;
    else process.env.EXPO_PUBLIC_API_URL = previousApiUrl;
  }
});
