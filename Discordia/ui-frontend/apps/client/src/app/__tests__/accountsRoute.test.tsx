import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {useAuth} from '@discordia/auth';
import AccountsRoute from '../accounts';
import WelcomeRoute from '../welcome';
import {WelcomeScreen} from '../../features/welcome/view/WelcomeScreen';

const mockReplace = jest.fn();
const mockPush = jest.fn();
jest.mock('expo-router', () => ({
  useRouter: () => ({replace: mockReplace, push: mockPush}),
  useFocusEffect: jest.fn(),
  Redirect: () => null,
}));
jest.mock('@discordia/auth', () => ({useAuth: jest.fn()}));
jest.mock('../../shared/profile/ProfileProvider', () => ({
  useCachedOwnProfile: () => null,
}));

it.each([
  ['authenticated', '/home'],
  ['reauth-required', {pathname: '/login', params: {account: 'bruno'}}],
])(
  'opens the right destination after selector result %s',
  async (outcome, target) => {
    mockReplace.mockClear();
    const select = jest.fn().mockResolvedValue(outcome);
    (useAuth as jest.Mock).mockReturnValue({
      username: 'ana',
      status: 'authenticated',
      deviceAccounts: {
        accounts: [{username: 'bruno', sessionState: 'ready'}],
        availability: 'ready',
        accountLimit: 5,
      },
      selectDeviceAccount: select,
      refreshDeviceAccounts: jest.fn(),
      removeDeviceAccount: jest.fn(),
      cancelTwoFactor: jest.fn(),
    });
    await render(<AccountsRoute />);
    await fireEvent.press(
      screen.getByRole('button', {name: 'Seleccionar bruno'}),
    );
    await waitFor(() => expect(mockReplace).toHaveBeenCalledWith(target));
    expect(select).toHaveBeenCalledWith('bruno');
  },
);

jest.mock('../../features/welcome/view/WelcomeScreen', () => ({
  WelcomeScreen: jest.fn(() => null),
}));

it.each([
  [undefined, '/login'],
  [
    {
      availability: 'unavailable',
      accounts: [{username: 'ana', sessionState: 'ready'}],
    },
    '/login',
  ],
  [{accounts: [{username: 'ana', sessionState: 'ready'}]}, '/accounts'],
])(
  'opens the appropriate entry from welcome (%p)',
  async (deviceAccounts, target) => {
    mockPush.mockClear();
    (useAuth as jest.Mock).mockReturnValue({deviceAccounts});
    await render(<WelcomeRoute />);
    const {onLoginPress} = (WelcomeScreen as jest.Mock).mock.calls.at(-1)?.[0];
    onLoginPress();
    expect(mockPush).toHaveBeenCalledWith(target);
  },
);
