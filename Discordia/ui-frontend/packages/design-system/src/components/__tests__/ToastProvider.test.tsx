import {act, renderHook, screen} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import {ToastProvider, useToast} from '../ToastProvider';

it('un cierre tardío no oculta el aviso que lo reemplazó', async () => {
  const {result} = await renderHook(() => useToast(), {
    wrapper: ({children}: {children: ReactNode}) => (
      <ToastProvider>{children}</ToastProvider>
    ),
  });

  let firstId = 0;
  await act(async () => {
    firstId = result.current.showToast({message: 'Primer aviso'});
    result.current.showToast({message: 'Aviso vigente'});
  });

  await act(async () => {
    result.current.hideToast(firstId);
  });
  expect(screen.getByText('Aviso vigente')).toBeOnTheScreen();

  await act(async () => {
    result.current.hideToast();
  });
  expect(screen.queryByText('Aviso vigente')).toBeNull();
});
