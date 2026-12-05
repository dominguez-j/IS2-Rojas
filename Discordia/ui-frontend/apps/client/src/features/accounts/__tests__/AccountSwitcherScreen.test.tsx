import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {AccountSwitcherScreen} from '../view/AccountSwitcherScreen';

const options = {
  accounts: [
    {username: 'ana', sessionState: 'ready' as const},
    {username: 'bruno', sessionState: 'reauth_required' as const},
  ],
  accountLimit: 2,
  currentUsername: 'ana',
  currentAlias: 'Ana del equipo',
  unavailable: false,
  onSelect: jest.fn().mockResolvedValue(undefined),
  onRemove: jest.fn().mockResolvedValue(undefined),
  onAdd: jest.fn(),
  onReload: jest.fn().mockResolvedValue(undefined),
  onClose: jest.fn(),
};

it('labels the active account, displays the actual limit, and can select an expired account', async () => {
  await render(<AccountSwitcherScreen {...options} />);
  expect(
    screen.getByRole('button', {name: 'ana, cuenta activa'}),
  ).toBeDisabled();
  expect(screen.getByTestId('device-accounts-scroll').props.style).toEqual(
    expect.objectContaining({flexGrow: 0, flexShrink: 1}),
  );
  expect(screen.getByText('Ana del equipo')).toBeOnTheScreen();
  expect(screen.getByText('2 de 2 cuentas guardadas')).toBeOnTheScreen();
  expect(screen.getByRole('button', {name: 'Agregar cuenta'})).toBeDisabled();
  expect(screen.getByText('Requiere iniciar sesión')).toBeOnTheScreen();
  await fireEvent.press(
    screen.getByRole('button', {name: 'Seleccionar bruno'}),
  );
  expect(options.onSelect).toHaveBeenCalledWith('bruno');
});

it('asks for confirmation and keeps the row when removal fails', async () => {
  const onRemove = jest.fn().mockRejectedValue(new Error('Indisponible'));
  await render(<AccountSwitcherScreen {...options} onRemove={onRemove} />);
  await fireEvent.press(
    screen.getByRole('button', {name: 'Quitar bruno de esta instalación'}),
  );
  expect(onRemove).not.toHaveBeenCalled();
  await fireEvent.press(screen.getByRole('button', {name: 'Confirmar retiro'}));
  await waitFor(() =>
    expect(screen.getByRole('alert')).toHaveTextContent(
      /No se confirmó el retiro/,
    ),
  );
  expect(
    screen.getByRole('button', {name: 'Seleccionar bruno'}),
  ).toBeOnTheScreen();
});
