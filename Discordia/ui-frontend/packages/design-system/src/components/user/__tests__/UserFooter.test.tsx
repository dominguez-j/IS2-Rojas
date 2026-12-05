import {fireEvent, render, screen} from '@testing-library/react-native';

import {UserFooter} from '../UserFooter';

it('permite abrir el perfil y salir aunque todavía no haya datos del usuario', async () => {
  const onPress = jest.fn();
  await render(
    <UserFooter
      profile={null}
      avatarUri={null}
      onPress={onPress}
      muted={false}
      deafened={false}
      onToggleMute={jest.fn()}
      onToggleDeafen={jest.fn()}
    />,
  );

  fireEvent.press(screen.getByRole('button', {name: 'Abrir perfil'}));
  expect(onPress).toHaveBeenCalledTimes(1);
  expect(screen.getByText('Perfil')).toBeOnTheScreen();
});
