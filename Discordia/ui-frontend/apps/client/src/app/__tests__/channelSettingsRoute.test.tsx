import {render} from '@testing-library/react-native';

import ChannelSettingsRoute from '../channel-settings';

const mockDismissTo = jest.fn();
let mockOnDeleted: (() => void) | undefined;

jest.mock('expo-router', () => ({
  useRouter: () => ({dismissTo: mockDismissTo, replace: jest.fn()}),
  useLocalSearchParams: () => ({channelId: 'ch-1', serverId: 'srv-1'}),
}));
jest.mock('@discordia/auth', () => ({
  useAuth: () => ({apiClient: {}, username: 'nico'}),
}));
jest.mock('../../shared/realtime/RealtimeProvider', () => ({
  useMessagingSocket: () => null,
}));
jest.mock('../../shared/profile/ProfileProvider', () => ({
  usePublicProfiles: () => null,
}));
jest.mock('../../features/server/view/ChannelSettingsScreen', () => ({
  ChannelSettingsScreen: ({onDeleted}: {onDeleted: () => void}) => {
    mockOnDeleted = onDeleted;
    return null;
  },
}));

it('al borrar el canal vuelve al mismo servidor y lo refresca, no al inicio', async () => {
  await render(<ChannelSettingsRoute />);

  mockOnDeleted?.();

  expect(mockDismissTo).toHaveBeenCalledWith({
    pathname: '/home',
    params: {selectServerId: 'srv-1', refreshToken: expect.any(String)},
  });
});
