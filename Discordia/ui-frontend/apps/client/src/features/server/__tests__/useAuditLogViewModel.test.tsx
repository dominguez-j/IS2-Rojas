import {act, renderHook} from '@testing-library/react-native';

import type {ServerRepository} from '../model/ServerRepository';
import {useAuditLogViewModel} from '../viewmodel/useAuditLogViewModel';

describe('useAuditLogViewModel', () => {
  function repository(entries: unknown[]): ServerRepository {
    return {
      listAuditLog: jest.fn().mockResolvedValue(entries),
    } as unknown as ServerRepository;
  }

  async function renderLoaded(entries: unknown[]) {
    const view = await renderHook(() =>
      useAuditLogViewModel({serverId: 'dv', repository: repository(entries)}),
    );
    await act(async () => {
      await view.result.current.reload();
    });
    return view;
  }

  it('carga las entradas del registro', async () => {
    const entries = [
      {
        id: 2,
        action: 'ban',
        actor: 'mateo',
        target: 'nico',
        createdAt: '2026-10-06T12:00:00Z',
      },
    ];
    const {result} = await renderLoaded(entries);

    expect(result.current.entries).toEqual(entries);
    expect(result.current.isLoading).toBe(false);
  });

  it('expone un error si no se puede cargar', async () => {
    const {result} = await renderHook(() =>
      useAuditLogViewModel({
        serverId: 'dv',
        repository: {
          listAuditLog: jest.fn().mockRejectedValue(new Error('boom')),
        } as unknown as ServerRepository,
      }),
    );
    await act(async () => {
      await result.current.reload();
    });

    expect(result.current.error).toBe(
      'No se pudo cargar el registro de auditoría. Intentá de nuevo.',
    );
    expect(result.current.isLoading).toBe(false);
  });

  it('pide la primera pagina con el tamaño de pagina', async () => {
    const repo = repository([]);
    const {result} = await renderHook(() =>
      useAuditLogViewModel({serverId: 'dv', repository: repo, pageSize: 2}),
    );
    await act(async () => {
      await result.current.reload();
    });

    expect(repo.listAuditLog).toHaveBeenCalledWith('dv', {limit: 2});
    expect(result.current.hasMore).toBe(false);
  });

  it('carga la pagina siguiente con el id de la ultima entrada y descarta repetidas', async () => {
    const listAuditLog = jest
      .fn()
      .mockResolvedValueOnce([
        {id: 5, action: 'ban'},
        {id: 4, action: 'kick'},
      ])
      .mockResolvedValueOnce([
        {id: 4, action: 'kick'},
        {id: 3, action: 'mute'},
      ])
      .mockResolvedValueOnce([{id: 2, action: 'unmute'}]);
    const repo = {listAuditLog} as unknown as ServerRepository;
    const {result} = await renderHook(() =>
      useAuditLogViewModel({serverId: 'dv', repository: repo, pageSize: 2}),
    );

    await act(async () => {
      await result.current.reload();
    });
    expect(result.current.hasMore).toBe(true);

    await act(async () => {
      await result.current.loadMore();
    });
    expect(listAuditLog).toHaveBeenLastCalledWith('dv', {before: 4, limit: 2});
    expect(result.current.entries.map(entry => entry.id)).toEqual([5, 4, 3]);
    expect(result.current.hasMore).toBe(true);

    await act(async () => {
      await result.current.loadMore();
    });
    expect(listAuditLog).toHaveBeenLastCalledWith('dv', {before: 3, limit: 2});
    expect(result.current.entries.map(entry => entry.id)).toEqual([5, 4, 3, 2]);
    expect(result.current.hasMore).toBe(false);
    expect(result.current.isLoadingMore).toBe(false);
  });

  it('conserva lo cargado y expone el error si falla la pagina siguiente', async () => {
    const listAuditLog = jest
      .fn()
      .mockResolvedValueOnce([
        {id: 5, action: 'ban'},
        {id: 4, action: 'kick'},
      ])
      .mockRejectedValueOnce(new Error('boom'));
    const repo = {listAuditLog} as unknown as ServerRepository;
    const {result} = await renderHook(() =>
      useAuditLogViewModel({serverId: 'dv', repository: repo, pageSize: 2}),
    );
    await act(async () => {
      await result.current.reload();
    });

    await act(async () => {
      await result.current.loadMore();
    });

    expect(result.current.entries.map(entry => entry.id)).toEqual([5, 4]);
    expect(result.current.error).toBe(
      'No se pudo cargar el registro de auditoría. Intentá de nuevo.',
    );
    expect(result.current.isLoadingMore).toBe(false);
  });
});
