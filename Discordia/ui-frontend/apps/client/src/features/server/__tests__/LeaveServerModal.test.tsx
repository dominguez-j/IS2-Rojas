import {fireEvent, render, screen} from '@testing-library/react-native';
import type {ComponentProps} from 'react';

import type {ServerSummary} from '../model/ServerModel';
import {LeaveServerModal} from '../view/components/LeaveServerModal';

const server: ServerSummary = {
  id: 'dv',
  name: 'Devs Club',
  label: 'DV',
  color: '#3B82F6',
  ownerUsername: 'mateo',
};

async function renderModal(
  overrides: Partial<ComponentProps<typeof LeaveServerModal>> = {},
) {
  const props = {
    server,
    step: 'confirm' as const,
    isLeaving: false,
    error: null,
    onConfirm: jest.fn(),
    onCancel: jest.fn(),
    onOpenSettings: jest.fn(),
    ...overrides,
  };
  await render(<LeaveServerModal {...props} />);
  return {props};
}

describe('LeaveServerModal', () => {
  it('no renderiza nada sin servidor', async () => {
    await renderModal({server: null});

    expect(screen.queryByTestId('leave-server-modal')).toBeNull();
  });

  it('pide confirmar la salida a un miembro', async () => {
    const {props} = await renderModal();

    expect(screen.getByText('¿Abandonar Devs Club?')).toBeTruthy();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Abandonar servidor'}),
    );

    expect(props.onConfirm).toHaveBeenCalledTimes(1);
  });

  it('al propietario le explica que debe transferir o eliminar y no ofrece salir', async () => {
    const {props} = await renderModal({step: 'ownerBlocked'});

    expect(screen.getByText('No podés abandonar tu servidor')).toBeTruthy();
    expect(
      screen.queryByRole('button', {name: 'Abandonar servidor'}),
    ).toBeNull();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Ir a ajustes del servidor'}),
    );
    expect(props.onOpenSettings).toHaveBeenCalledWith('dv');
  });

  it('muestra el error y permite cancelar', async () => {
    const {props} = await renderModal({
      error: 'No se pudo abandonar el servidor.',
    });

    expect(screen.getByText('No se pudo abandonar el servidor.')).toBeTruthy();
    await fireEvent.press(screen.getByRole('button', {name: 'Cancelar'}));

    expect(props.onCancel).toHaveBeenCalledTimes(1);
  });
});
