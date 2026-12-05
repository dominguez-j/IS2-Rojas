import {fireEvent, render, screen} from '@testing-library/react-native';

import {CompactProfileContent} from '../view/components/CompactProfileContent';

it('conserva la identidad guardada y permite reintentar si falla la carga remota', async () => {
  const onRetry = jest.fn();
  await render(
    <CompactProfileContent
      profile={{
        username: 'ana',
        alias: 'Ana',
        description: 'Disponible para hablar',
        state: 'idle',
        fallbackColor: '#123456',
        photo: null,
      }}
      loading={false}
      onRetry={onRetry}
    />,
  );

  expect(screen.getByText('Ana')).toBeOnTheScreen();
  expect(screen.getByText('Disponible para hablar')).toBeOnTheScreen();
  expect(
    screen.getByText(
      'No pudimos actualizar la información. Se muestra tu perfil guardado.',
    ),
  ).toBeOnTheScreen();
  fireEvent.press(
    screen.getByRole('button', {name: 'Reintentar carga de perfil'}),
  );
  expect(onRetry).toHaveBeenCalledTimes(1);
});
