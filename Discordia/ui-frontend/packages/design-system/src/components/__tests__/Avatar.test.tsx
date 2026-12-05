import {act, fireEvent, render, screen} from '@testing-library/react-native';

import {Avatar} from '../Avatar';
import {StateAvatar} from '../StateAvatar';

describe('Avatar', () => {
  it('muestra una imagen empaquetada y vuelve a la inicial si falla', async () => {
    await render(
      <Avatar label="J" source={{uri: 'asset:/foto.jpg'}} testID="avatar" />,
    );

    expect(screen.getByTestId('avatar-image').props.source).toEqual({
      uri: 'asset:/foto.jpg',
    });
    expect(screen.queryByText('J')).toBeNull();

    await act(async () => {
      fireEvent(screen.getByTestId('avatar-image'), 'error');
    });
    expect(screen.getByText('J')).toBeOnTheScreen();
  });

  it('la foto remota tiene prioridad sobre la empaquetada', async () => {
    await render(
      <Avatar
        label="J"
        uri="https://example.com/remota"
        source={{uri: 'asset:/foto.jpg'}}
        testID="avatar"
      />,
    );

    expect(screen.getByTestId('avatar-image').props.source).toEqual({
      uri: 'https://example.com/remota',
    });
  });

  it('muestra la inicial si falla la imagen y prueba una URL nueva', async () => {
    const view = await render(
      <Avatar
        label="M"
        color="#123456"
        uri="https://example.com/old"
        testID="avatar"
      />,
    );

    expect(screen.getByText('M')).toBeOnTheScreen();
    await act(async () => {
      fireEvent(screen.getByTestId('avatar-image'), 'load');
    });
    expect(screen.queryByText('M')).toBeNull();

    await act(async () => {
      fireEvent(screen.getByTestId('avatar-image'), 'error');
    });
    expect(screen.getByText('M')).toBeOnTheScreen();
    expect(screen.getByTestId('avatar').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#123456'}),
      ]),
    );

    await view.rerender(
      <Avatar
        label="M"
        color="#123456"
        uri="https://example.com/new"
        testID="avatar"
      />,
    );
    expect(screen.getByTestId('avatar-image').props.source).toEqual({
      uri: 'https://example.com/new',
    });
  });

  it('usa un anillo fino para la presencia', async () => {
    await render(
      <StateAvatar label="M" stateColor="#3FB980" testID="avatar" />,
    );
    expect(screen.getByTestId('avatar').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#3FB980', borderWidth: 2}),
      ]),
    );
  });
});

it('proyecta el círculo normalizado de una imagen rectangular sin recortar sus bytes', async () => {
  await render(
    <Avatar
      label="M"
      uri="file:///avatar.webp"
      size={48}
      testID="crop-avatar"
      crop={{
        width: 800,
        height: 600,
        centerX: 4500,
        centerY: 5000,
        radius: 8000,
      }}
    />,
  );
  const image = screen.getByTestId('crop-avatar-image');
  expect(image.props.resizeMode).toBe('stretch');
  expect(image.props.style).toMatchObject({
    width: 80,
    height: 60,
    left: -12,
    top: -6,
  });
});

it('ignora un recorte corrupto en lugar de generar dimensiones infinitas', async () => {
  await render(
    <Avatar
      label="M"
      uri="file:///avatar.webp"
      size={48}
      testID="invalid-crop"
      crop={{width: 800, height: 600, centerX: 5000, centerY: 5000, radius: 0}}
    />,
  );
  expect(screen.getByTestId('invalid-crop-image').props.resizeMode).toBe(
    'cover',
  );
  expect(screen.getByTestId('invalid-crop-image').props.style).toMatchObject({
    width: 48,
    height: 48,
  });
});
