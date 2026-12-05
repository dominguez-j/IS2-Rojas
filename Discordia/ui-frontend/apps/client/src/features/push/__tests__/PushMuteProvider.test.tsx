import {fireEvent, render, screen} from '@testing-library/react-native';
import {Pressable, Text} from 'react-native';

import {PushMuteProvider, useOpenPushMute} from '../view/PushMuteProvider';

const target = {scope: 'channel', id: 'channel-id', label: 'general'} as const;

function Entry() {
  const open = useOpenPushMute();
  return open ? (
    <Pressable accessibilityRole="button" onPress={() => open(target)}>
      <Text>Notificaciones del canal</Text>
    </Pressable>
  ) : null;
}

test('permite silenciar por cinco minutos y reactivar las notificaciones', async () => {
  const repository = {
    get: jest.fn().mockResolvedValue({muted: false, mutedUntil: null}),
    mute: jest
      .fn()
      .mockResolvedValue({muted: true, mutedUntil: '2026-11-13T22:30:00Z'}),
    unmute: jest.fn().mockResolvedValue(undefined),
  };

  await render(
    <PushMuteProvider repository={repository}>
      <Entry />
    </PushMuteProvider>,
  );
  expect(repository.get).not.toHaveBeenCalled();
  await fireEvent.press(
    screen.getByRole('button', {name: 'Notificaciones del canal'}),
  );
  await fireEvent.press(await screen.findByRole('button', {name: '5 minutos'}));
  expect(repository.mute).toHaveBeenCalledWith(target, '0d0h5m');
  await fireEvent.press(
    await screen.findByRole('button', {name: 'Reactivar notificaciones'}),
  );
  expect(repository.unmute).toHaveBeenCalledWith(target);
  expect(
    await screen.findByRole('button', {name: 'Indefinidamente'}),
  ).toBeTruthy();
});

test('oculta el acceso cuando la feature está deshabilitada', async () => {
  await render(
    <PushMuteProvider repository={null}>
      <Entry />
    </PushMuteProvider>,
  );
  expect(screen.queryByText('Notificaciones del canal')).toBeNull();
});
