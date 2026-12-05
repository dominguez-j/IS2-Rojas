import {act, renderHook, waitFor} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import type {BlockRepository} from '../../../features/blocks/model/BlockRepository';
import {BlocksProvider, useBlocks} from '../BlocksProvider';

function repository(): BlockRepository {
  return {
    list: jest
      .fn()
      .mockResolvedValue([
        {username: 'mateo', createdAt: '2026-11-24T00:00:00Z'},
      ]),
    block: jest.fn().mockResolvedValue(undefined),
    unblock: jest.fn().mockResolvedValue(undefined),
  };
}

it('carga la lista y mantiene el estado local al bloquear y desbloquear', async () => {
  const blocks = repository();
  const {result} = await renderHook(() => useBlocks(), {
    wrapper: ({children}: {children: ReactNode}) => (
      <BlocksProvider repository={blocks}>{children}</BlocksProvider>
    ),
  });

  await waitFor(() => expect(result.current.isBlocked('Mateo')).toBe(true));
  expect(result.current.users).toHaveLength(1);

  await act(async () => {
    await result.current.block('Ana');
  });
  expect(result.current.isBlocked('ana')).toBe(true);
  expect(blocks.block).toHaveBeenCalledWith('ana');

  await act(async () => {
    await result.current.unblock('MATEO');
  });
  expect(result.current.isBlocked('mateo')).toBe(false);
  expect(blocks.unblock).toHaveBeenCalledWith('mateo');
});
