import {act, renderHook} from '@testing-library/react-native';

import {LeaveServerError} from '../model/ServerErrors';
import type {ServerSummary} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {useLeaveServerViewModel} from '../viewmodel/useLeaveServerViewModel';

const server: ServerSummary = {
  id: 'dv',
  name: 'Devs Club',
  label: 'DV',
  color: '#3B82F6',
  ownerUsername: 'mateo',
};

async function setup(
  currentUsername: string | null,
  leaveServer = jest.fn().mockResolvedValue(undefined),
) {
  const repository = {leaveServer} as unknown as ServerRepository;
  const onLeft = jest.fn();
  const hook = await renderHook(() =>
    useLeaveServerViewModel({repository, currentUsername, onLeft}),
  );
  return {...hook, leaveServer, onLeft};
}

describe('useLeaveServerViewModel', () => {
  it('a un miembro le pide confirmar y, al confirmar, abandona el servidor', async () => {
    const {result, leaveServer, onLeft} = await setup('lucia');

    await act(async () => {
      result.current.open(server);
    });
    expect(result.current.step).toBe('confirm');

    await act(async () => {
      await result.current.confirm();
    });

    expect(leaveServer).toHaveBeenCalledWith('dv');
    expect(onLeft).toHaveBeenCalledWith('dv');
    expect(result.current.server).toBeNull();
  });

  it('al propietario lo bloquea sin llamar al backend', async () => {
    const {result, leaveServer, onLeft} = await setup('mateo');

    await act(async () => {
      result.current.open(server);
    });
    expect(result.current.step).toBe('ownerBlocked');

    await act(async () => {
      await result.current.confirm();
    });

    expect(leaveServer).not.toHaveBeenCalled();
    expect(onLeft).not.toHaveBeenCalled();
  });

  it('si el backend responde que es el propietario pasa al paso bloqueado', async () => {
    const {result, onLeft} = await setup(
      'lucia',
      jest.fn().mockRejectedValue(new LeaveServerError('owner')),
    );

    await act(async () => {
      result.current.open(server);
    });
    await act(async () => {
      await result.current.confirm();
    });

    expect(result.current.step).toBe('ownerBlocked');
    expect(result.current.server).toEqual(server);
    expect(onLeft).not.toHaveBeenCalled();
  });

  it('si ya no era miembro lo trata como salida exitosa', async () => {
    const {result, onLeft} = await setup(
      'lucia',
      jest.fn().mockRejectedValue(new LeaveServerError('notMember')),
    );

    await act(async () => {
      result.current.open(server);
    });
    await act(async () => {
      await result.current.confirm();
    });

    expect(onLeft).toHaveBeenCalledWith('dv');
    expect(result.current.server).toBeNull();
  });

  it('ante un error inesperado deja el modal abierto con un mensaje', async () => {
    const {result, onLeft} = await setup(
      'lucia',
      jest.fn().mockRejectedValue(new Error('network')),
    );

    await act(async () => {
      result.current.open(server);
    });
    await act(async () => {
      await result.current.confirm();
    });

    expect(result.current.error).toBe(
      'No se pudo abandonar el servidor. Intentá de nuevo.',
    );
    expect(result.current.server).toEqual(server);
    expect(onLeft).not.toHaveBeenCalled();
  });
});
