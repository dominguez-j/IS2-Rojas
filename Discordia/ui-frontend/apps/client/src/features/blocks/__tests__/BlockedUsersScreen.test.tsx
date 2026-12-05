import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {SafeAreaProvider} from 'react-native-safe-area-context';

import {ToastProvider} from '@discordia/design-system';

import {useBlocks} from '../../../shared/blocks/BlocksProvider';
import {BlockedUsersScreen} from '../view/BlockedUsersScreen';

jest.mock('../../../shared/blocks/BlocksProvider', () => ({
  useBlocks: jest.fn(),
}));

type Blocks = ReturnType<typeof useBlocks>;

function blocks(overrides: Partial<Blocks> = {}): Blocks {
  return {
    users: [],
    loading: false,
    error: null,
    isBlocked: () => false,
    block: jest.fn(async () => {}),
    unblock: jest.fn(async () => {}),
    requestBlock: jest.fn(),
    refresh: jest.fn(async () => {}),
    ...overrides,
  };
}

const blocked = (username: string) => ({
  username,
  createdAt: '2026-11-28T12:00:00Z',
});

async function renderScreen(state: Blocks) {
  jest.mocked(useBlocks).mockReturnValue(state);
  await render(
    <SafeAreaProvider
      initialMetrics={{
        frame: {x: 0, y: 0, width: 1024, height: 768},
        insets: {top: 0, left: 0, right: 0, bottom: 0},
      }}>
      <ToastProvider>
        <BlockedUsersScreen onClose={jest.fn()} />
      </ToastProvider>
    </SafeAreaProvider>,
  );
}

describe('BlockedUsersScreen', () => {
  it('sin bloqueos explica que el bloqueo corta el contacto en los dos sentidos', async () => {
    await renderScreen(blocks());

    expect(screen.getByText('No hay usuarios bloqueados')).toBeOnTheScreen();
    expect(screen.getByText(/ninguno de los dos podrá/)).toBeOnTheScreen();
  });

  it('resume la cantidad de bloqueados en singular y en plural', async () => {
    await renderScreen(blocks({users: [blocked('ana')]}));
    expect(screen.getByText('Tenés 1 usuario bloqueado')).toBeOnTheScreen();

    await renderScreen(blocks({users: [blocked('ana'), blocked('leo')]}));
    expect(screen.getByText('Tenés 2 usuarios bloqueados')).toBeOnTheScreen();
  });

  it('desbloquea al usuario elegido', async () => {
    const state = blocks({users: [blocked('ana'), blocked('leo')]});
    await renderScreen(state);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Desbloquear a @leo'}),
    );

    await waitFor(() => expect(state.unblock).toHaveBeenCalledWith('leo'));
  });

  it('mientras carga no muestra el resumen ni el estado vacío', async () => {
    await renderScreen(blocks({loading: true}));

    expect(screen.getByText('Cargando usuarios bloqueados…')).toBeOnTheScreen();
    expect(screen.queryByText('No hay usuarios bloqueados')).toBeNull();
  });
});
