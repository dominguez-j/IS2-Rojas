import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {useAuth} from '@discordia/auth';
import {ToastProvider} from '@discordia/design-system';

import ServerSettingsRoute from '../server-settings';

const mockGetServerDetail = jest.fn();
// Estables como en la app: si cambian en cada render, el repositorio se recrea y el detalle
// se vuelve a pedir.
const mockSocket = {};
const mockAuth = {apiClient: {}, username: null};

jest.mock('expo-router', () => ({
  useRouter: () => ({
    replace: jest.fn(),
    push: jest.fn(),
    back: jest.fn(),
    canGoBack: () => false,
  }),
  useLocalSearchParams: () => ({serverId: 'server-1'}),
}));
jest.mock('@discordia/auth', () => ({useAuth: jest.fn()}));
jest.mock('../../shared/realtime/RealtimeProvider', () => ({
  useMessagingSocket: () => mockSocket,
}));
jest.mock('../../shared/profile/ProfileProvider', () => ({
  usePublicProfiles: () => null,
}));
jest.mock('../../features/server/data/HttpServerRepository', () => ({
  HttpServerRepository: jest.fn().mockImplementation(() => ({
    getServerDetail: mockGetServerDetail,
  })),
}));
jest.mock('../../features/roles/data/HttpRoleRepository', () => ({
  HttpRoleRepository: jest.fn().mockImplementation(() => ({
    listRoles: jest.fn().mockResolvedValue([]),
  })),
}));

describe('ajustes del servidor · error de carga', () => {
  beforeEach(() => {
    mockGetServerDetail.mockReset();
    (useAuth as jest.Mock).mockReturnValue(mockAuth);
  });

  it('no queda en "Cargando…" si falla el detalle y permite reintentar', async () => {
    // El reintento queda pendiente a propósito: alcanza con ver que vuelve a pedir el detalle
    // y sale del estado de error, sin montar todas las secciones de ajustes.
    mockGetServerDetail
      .mockRejectedValueOnce(new Error('sin red'))
      .mockReturnValueOnce(new Promise(() => undefined));

    await render(
      <ToastProvider>
        <ServerSettingsRoute />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('server-settings-load-error'),
      ).toBeOnTheScreen(),
    );
    expect(screen.queryByTestId('server-settings-loading')).toBeNull();

    await fireEvent.press(screen.getByTestId('server-settings-retry'));

    await waitFor(() =>
      expect(screen.getByTestId('server-settings-loading')).toBeOnTheScreen(),
    );
    expect(mockGetServerDetail).toHaveBeenCalledTimes(2);
  });
});
