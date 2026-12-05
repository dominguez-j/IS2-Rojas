import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {ServerDetail, ServerMember} from '../../server/model/ServerModel';
import type {ServerRepository} from '../../server/model/ServerRepository';
import {MembersContent} from '../../server/view/components/MembersContent';
import type {Role} from '../../roles/model/RoleModel';
import type {OwnershipTransfer} from '../model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../model/OwnershipTransferRepository';
import {ReceivedOwnershipTransferModal} from '../view/ReceivedOwnershipTransferModal';

/** Rol con permisos de moderación para que el menú de acciones esté disponible. */
const modRole: Role = {
  roleId: 1,
  name: 'Mod',
  color: '#10B981',
  position: 2,
  permissions: ['kick_members', 'ban_members'],
};

const server: ServerDetail = {
  id: 'dv',
  name: 'Devs Club',
  label: 'DC',
  color: '#3B82F6',
  ownerUsername: 'owner',
  // juan tiene rol Mod con kick/ban: así lo devuelve `myPermissions` del detalle.
  myPermissions: ['kick_members', 'ban_members'],
  categories: [],
};

const members: ServerMember[] = [
  {
    id: 'owner',
    username: 'owner',
    name: 'Owner',
    initials: 'OW',
    color: '#10B981',
    state: 'online',
  },
  // juan tiene un rol con permisos de moderación: sin él la fila no ofrece acciones.
  {
    id: 'juan',
    username: 'juan',
    name: 'Juan',
    initials: 'JU',
    color: '#3B82F6',
    state: 'online',
    roles: ['Mod'],
  },
];

const pending: OwnershipTransfer = {
  id: 't-1',
  serverId: 'dv',
  serverName: 'Devs Club',
  fromUsername: 'owner',
  toUsername: 'juan',
  status: 'pending',
};

function serverRepositoryMock(): ServerRepository {
  return {
    listServerMembers: jest.fn().mockResolvedValue(members),
    muteMember: jest.fn(),
    unmuteMember: jest.fn(),
    listMutedMembers: jest.fn().mockResolvedValue([]),
  } as unknown as ServerRepository;
}

function transferRepositoryMock(
  pendingTransfer: OwnershipTransfer | null = null,
): jest.Mocked<OwnershipTransferRepository> {
  return {
    requestTransfer: jest.fn().mockResolvedValue(pending),
    getPendingTransfer: jest.fn().mockResolvedValue(pendingTransfer),
    listReceivedTransfers: jest.fn().mockResolvedValue([]),
    acceptTransfer: jest.fn(),
    rejectTransfer: jest.fn(),
  };
}

async function renderMembers(
  currentUsername: string,
  transferRepository: OwnershipTransferRepository,
) {
  await render(
    <ToastProvider>
      <MembersContent
        server={server}
        repository={serverRepositoryMock()}
        currentUsername={currentUsername}
        roles={[modRole]}
        transferRepository={transferRepository}
      />
    </ToastProvider>,
  );
  await waitFor(() => expect(screen.getByText('@juan')).toBeOnTheScreen());
}

describe('Transferir propiedad desde Ajustes → Miembros', () => {
  it('el propietario confirma y se envía la solicitud al miembro elegido', async () => {
    const transferRepository = transferRepositoryMock();
    await renderMembers('owner', transferRepository);

    await fireEvent.press(screen.getByTestId('member-actions-juan'));
    await fireEvent.press(screen.getByTestId('transfer-ownership-juan'));

    expect(
      screen.getByTestId('transfer-ownership-confirm-modal'),
    ).toBeOnTheScreen();
    await fireEvent.press(
      screen.getByTestId('transfer-ownership-confirm-button'),
    );

    await waitFor(() =>
      expect(transferRepository.requestTransfer).toHaveBeenCalledWith(
        'dv',
        'juan',
      ),
    );
    await waitFor(() =>
      expect(
        screen.getByTestId('pending-ownership-transfer'),
      ).toBeOnTheScreen(),
    );
    expect(screen.queryByTestId('transfer-ownership-confirm-modal')).toBeNull();
  });

  it('marca al propietario en la lista de miembros', async () => {
    await renderMembers('juan', transferRepositoryMock());

    expect(screen.getByTestId('settings-member-owner-owner')).toBeOnTheScreen();
    expect(screen.queryByTestId('settings-member-owner-juan')).toBeNull();
  });

  it('el propietario no puede transferirse el servidor a sí mismo', async () => {
    await renderMembers('owner', transferRepositoryMock());

    expect(screen.queryByTestId('member-actions-owner')).toBeNull();
    expect(screen.queryByTestId('transfer-ownership-owner')).toBeNull();
  });

  it('con una transferencia pendiente la opción queda deshabilitada', async () => {
    await renderMembers('owner', transferRepositoryMock(pending));
    await waitFor(() =>
      expect(
        screen.getByTestId('pending-ownership-transfer'),
      ).toBeOnTheScreen(),
    );

    await fireEvent.press(screen.getByTestId('member-actions-juan'));

    expect(screen.getByTestId('transfer-ownership-juan')).toBeDisabled();
    expect(screen.getByText('Transferencia pendiente')).toBeOnTheScreen();
  });

  it('un miembro que no es el propietario no ve la opción ni consulta pendientes', async () => {
    const transferRepository = transferRepositoryMock();
    await renderMembers('juan', transferRepository);

    await fireEvent.press(screen.getByTestId('member-actions-owner'));

    expect(screen.queryByTestId('transfer-ownership-owner')).toBeNull();
    expect(transferRepository.getPendingTransfer).not.toHaveBeenCalled();
  });
});

describe('ReceivedOwnershipTransferModal', () => {
  it('muestra quién transfiere qué servidor y delega aceptar, rechazar y posponer', async () => {
    const onAccept = jest.fn();
    const onReject = jest.fn();
    const onPostpone = jest.fn();
    await render(
      <ReceivedOwnershipTransferModal
        transfer={pending}
        isResponding={false}
        onAccept={onAccept}
        onReject={onReject}
        onPostpone={onPostpone}
      />,
    );

    expect(screen.getByText(/@owner/)).toBeOnTheScreen();
    expect(screen.getByText(/Devs Club/)).toBeOnTheScreen();

    await fireEvent.press(
      screen.getByTestId('accept-ownership-transfer-button'),
    );
    await fireEvent.press(screen.getByText('Rechazar'));
    await fireEvent.press(screen.getByLabelText('Cerrar'));

    expect(onAccept).toHaveBeenCalledTimes(1);
    expect(onReject).toHaveBeenCalledTimes(1);
    expect(onPostpone).toHaveBeenCalledTimes(1);
  });
});
