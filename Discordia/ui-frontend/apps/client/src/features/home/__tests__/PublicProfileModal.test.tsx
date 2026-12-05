import React from 'react';
import {signal} from '@preact/signals-react';
import type {
  CachedPublicProfile,
  CachedThumbnail,
} from '../../../shared/cache/PublicProfileCacheStore';
import {Store} from '../../../shared/repository/store';
import {StyleSheet} from 'react-native';
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import type {ServerMember} from '../../server/model/ServerModel';
import {PublicProfileModal} from '../view/PublicProfileModal';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';

const member: ServerMember = {
  id: 'vale',
  name: 'Vale Torres',
  initials: 'VT',
  color: '#EC4899',
  state: 'online',
  username: 'valetorres',
  description: 'Ilustradora y amante de los gatos.',
  statusText: 'Dibujando',
  joinedAt: '2024-03-02',
};

describe('PublicProfileModal', () => {
  it('muestra el perfil público en una ventana de solo lectura y permite cerrarla', async () => {
    const onClose = jest.fn();
    const onAvatarPress = jest.fn();
    await render(
      <PublicProfileModal
        member={member}
        visible
        onClose={onClose}
        onAvatarPress={onAvatarPress}
      />,
    );

    expect(screen.getByText('Vale Torres')).toBeTruthy();
    expect(screen.getByText('@valetorres')).toBeTruthy();
    expect(screen.getByTestId('member-profile-identity').props.style).toEqual(
      expect.objectContaining({
        flexDirection: 'column',
        alignItems: 'flex-start',
      }),
    );
    expect(screen.getByTestId('member-profile-identity').props.style).toEqual(
      expect.objectContaining({
        flexDirection: 'column',
        alignItems: 'flex-start',
      }),
    );
    expect(screen.getByText(member.description!)).toBeTruthy();
    expect(screen.getByText('Dibujando')).toBeTruthy();
    expect(screen.getByText('2 de marzo de 2024')).toBeTruthy();
    expect(
      screen.getByTestId('readonly-field-Descripción-value').props.style,
    ).not.toEqual(expect.objectContaining({backgroundColor: '#14151B'}));
    expect(screen.queryByText('Guardar')).toBeNull();
    expect(screen.getByTestId('member-profile-close')).toHaveTextContent('✕');
    expect(
      screen.getByTestId('member-profile-backdrop-blur'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('member-profile-close').props.style).toEqual(
      expect.objectContaining({
        width: 36,
        height: 36,
        borderRadius: 18,
        backgroundColor: '#14151B',
      }),
    );
    expect(screen.getByTestId('member-profile-avatar').props.style).toEqual(
      expect.objectContaining({position: 'relative'}),
    );

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Ampliar foto del perfil de Vale Torres',
      }),
    );
    expect(onAvatarPress).toHaveBeenCalledTimes(1);

    await fireEvent.press(screen.getByTestId('member-profile-close'));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('dimensiona la tarjeta por contenido con tope, sin colapsar en native', async () => {
    await render(
      <PublicProfileModal
        member={member}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />,
    );

    // `flex: 1` sobre un padre de alto automático colapsa la tarjeta en
    // native (flexBasis 0 gana sobre height): quedaba solo con el padding,
    // sin contenido, y cualquier toque caía en el backdrop y la cerraba.
    const card = StyleSheet.flatten(
      screen.getByTestId('member-profile-card').props.style,
    );
    expect(card.flex).toBeUndefined();
    expect(card.maxHeight).toBeGreaterThan(0);

    // RN no encoge por defecto: sin flexShrink el contenido largo desbordaría
    // la tarjeta en lugar de hacer scroll dentro de ella.
    const scroll = StyleSheet.flatten(
      screen.getByTestId('member-profile-scroll').props.style,
    );
    expect(scroll.flexShrink).toBe(1);
    expect(
      screen.getByTestId('member-profile-scroll').props
        .showsVerticalScrollIndicator,
    ).toBe(false);
  });

  it('no presenta contenido cuando no hay miembro seleccionado', async () => {
    await render(
      <PublicProfileModal
        member={null}
        visible={false}
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />,
    );
    expect(screen.queryByText('Perfil')).toBeNull();
  });

  it('muestra el texto personalizado junto al nombre sin alterar la presencia', async () => {
    await render(
      <PublicProfileModal
        member={{...member, statusText: 'No molestar'}}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />,
    );

    expect(screen.getByTestId('member-profile-state').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#3FB980'}),
      ]),
    );
    expect(
      screen.getByTestId('member-profile-avatar-image').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#3FB980'}),
      ]),
    );
    expect(
      screen.getByTestId('member-profile-custom-status'),
    ).toHaveTextContent('No molestar');
    expect(
      screen.getByTestId('member-profile-custom-status').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({alignSelf: 'flex-start'}),
      ]),
    );
    expect(screen.getByText('En línea')).toBeTruthy();
  });

  it('no muestra el estado personalizado cuando no hay texto', async () => {
    await render(
      <PublicProfileModal
        member={{...member, statusText: ''}}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />,
    );

    expect(screen.queryByTestId('member-profile-custom-status')).toBeNull();
  });

  it('permite desactivar el blur del perfil público', async () => {
    await render(
      <PublicProfileModal
        member={member}
        visible
        blurred={false}
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />,
    );

    expect(screen.queryByTestId('member-profile-backdrop-blur')).toBeNull();
    expect(screen.getByTestId('member-profile-backdrop')).toBeOnTheScreen();
  });

  it('permite reportar al miembro desde el perfil público', async () => {
    const onReportPress = jest.fn();
    await render(
      <PublicProfileModal
        member={member}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
        onReportPress={onReportPress}
      />,
    );

    const button = screen.getByTestId('member-profile-report');
    expect(button).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Reportar a Vale Torres'}),
    ).toBeOnTheScreen();

    await fireEvent.press(button);
    expect(onReportPress).toHaveBeenCalledTimes(1);
  });

  it('no ofrece reportar cuando no se pasa el handler (perfil propio)', async () => {
    await render(
      <PublicProfileModal
        member={member}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />,
    );

    expect(screen.queryByTestId('member-profile-report')).toBeNull();
  });

  it('muestra la foto ampliada por encima del perfil', async () => {
    const onAvatarPreviewClose = jest.fn();
    await render(
      <PublicProfileModal
        member={member}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
        avatarPreviewVisible
        onAvatarPreviewClose={onAvatarPreviewClose}
      />,
    );

    expect(screen.getByTestId('dm-avatar-preview-image')).toBeOnTheScreen();
    expect(screen.getByTestId('dm-avatar-preview-backdrop')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('dm-avatar-preview-content'));
    expect(onAvatarPreviewClose).toHaveBeenCalledTimes(1);
  });
});

const remotePublicProfile = {
  profileId: 'remote-vale',
  username: 'valetorres',
  alias: 'Vale remoto',
  email: '',
  description: 'Descripción pública',
  photo: 'https://images.example/vale',
  createdAt: '2024-01-01',
  statusText: 'En el servidor',
  state: 'idle' as const,
  fallbackColor: '#123456',
  avatarCrop: {
    width: 800,
    height: 600,
    centerX: 5000,
    centerY: 5000,
    radius: 8000,
  },
};

function fakePublicRepository(
  getProfile: PublicProfileRepository['getProfile'],
): PublicProfileRepository {
  return {
    getProfile,
    getCachedProfile: jest.fn().mockResolvedValue(null),
    summaryFor: jest.fn(
      () =>
        ({store: new Store<CachedPublicProfile, unknown>()}) as ReturnType<
          PublicProfileRepository['summaryFor']
        >,
    ),
    refreshSummary: jest.fn().mockResolvedValue(undefined),
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
    getProfileSummary: jest.fn(),
    dispose: jest.fn(),
  };
}

const cachedSummary: CachedPublicProfile = {
  username: 'valetorres',
  profileId: 'remote-vale',
  alias: 'Vale cacheada',
  description: 'Descripción cacheada',
  state: 'online',
  statusText: 'En caché',
  createdAt: '2024-01-01',
  fallbackColor: '#654321',
  avatarUploadId: null,
  avatarCrop: null,
  thumbnailUri: 'https://images.example/cached-tn',
};

it('muestra el resumen cacheado mientras trae el perfil remoto y lo vuelve a consultar al reabrir', async () => {
  let resolve!: (value: typeof remotePublicProfile) => void;
  const repository = fakePublicRepository(
    jest.fn(
      () =>
        new Promise(done => {
          resolve = done;
        }),
    ),
  );
  const thumbnail = signal<CachedThumbnail | null>(null);
  const store = new Store<CachedPublicProfile, unknown>(cachedSummary);
  jest
    .mocked(repository.summaryFor)
    .mockReturnValue({thumbnail, store} as ReturnType<
      PublicProfileRepository['summaryFor']
    >);
  const view = (visible: boolean) => (
    <ProfileProvider repository={null} publicProfiles={repository}>
      <PublicProfileModal
        member={member}
        visible={visible}
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />
    </ProfileProvider>
  );
  const rendered = await render(view(true));
  expect(screen.getByText('Vale cacheada')).toBeOnTheScreen();
  expect(screen.getByText('Descripción cacheada')).toBeOnTheScreen();
  expect(screen.getByText('Actualizando perfil…')).toBeOnTheScreen();
  expect(
    screen.getByTestId('member-profile-avatar-image-image').props.source.uri,
  ).toBe('https://images.example/cached-tn');
  await act(async () => {
    resolve(remotePublicProfile);
  });
  expect(await screen.findByText('Vale remoto')).toBeOnTheScreen();
  expect(screen.queryByText('Actualizando perfil…')).toBeNull();
  expect(
    screen.getByTestId('member-profile-avatar-image-image').props.source.uri,
  ).toBe(remotePublicProfile.photo);
  await act(async () => {
    thumbnail.value = {
      avatarUploadId: 'new-upload',
      avatarCrop: null,
      fallbackColor: '#123456',
      thumbnailUri: 'https://images.example/new-tn',
    };
  });
  expect(
    screen.getByTestId('member-profile-avatar-image-image').props.source.uri,
  ).toBe('https://images.example/new-tn');
  expect(repository.getProfile).toHaveBeenCalledTimes(1);

  await rendered.rerender(view(false));
  await rendered.rerender(view(true));
  expect(screen.getByText('Actualizando perfil…')).toBeOnTheScreen();
  expect(repository.getProfile).toHaveBeenCalledTimes(2);
});

it('usa la copia local cuando la sesión todavía no tiene el resumen', async () => {
  const repository = fakePublicRepository(jest.fn(() => new Promise(() => {})));
  jest.mocked(repository.getCachedProfile).mockResolvedValue(cachedSummary);
  await render(
    <ProfileProvider repository={null} publicProfiles={repository}>
      <PublicProfileModal
        member={member}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />
    </ProfileProvider>,
  );
  expect(await screen.findByText('Vale cacheada')).toBeOnTheScreen();
  expect(screen.getByText('Actualizando perfil…')).toBeOnTheScreen();
  expect(repository.getCachedProfile).toHaveBeenCalledWith('valetorres');
});

it('conserva los datos conocidos y permite reintentar una consulta pública fallida', async () => {
  const repository = fakePublicRepository(
    jest
      .fn()
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce(remotePublicProfile),
  );
  await render(
    <ProfileProvider repository={null} publicProfiles={repository}>
      <PublicProfileModal
        member={member}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />
    </ProfileProvider>,
  );
  expect(
    await screen.findByText('No se pudo cargar el perfil público.'),
  ).toBeOnTheScreen();
  expect(screen.getByText(member.name)).toBeOnTheScreen();
  fireEvent.press(
    screen.getByRole('button', {name: 'Reintentar carga del perfil público'}),
  );
  expect(await screen.findByText('Vale remoto')).toBeOnTheScreen();
});

it('ignora una respuesta tardía al cambiar de miembro', async () => {
  let resolveOld!: (value: typeof remotePublicProfile) => void;
  const repository = fakePublicRepository(
    jest
      .fn()
      .mockImplementationOnce(
        () =>
          new Promise(done => {
            resolveOld = done;
          }),
      )
      .mockResolvedValueOnce({
        ...remotePublicProfile,
        username: 'ana',
        alias: 'Ana remoto',
      }),
  );
  const view = (selected: ServerMember) => (
    <ProfileProvider repository={null} publicProfiles={repository}>
      <PublicProfileModal
        member={selected}
        visible
        onClose={jest.fn()}
        onAvatarPress={jest.fn()}
      />
    </ProfileProvider>
  );
  const rendered = await render(view(member));
  await rendered.rerender(
    view({...member, id: 'ana', username: 'ana', name: 'Resumen Ana'}),
  );
  expect(await screen.findByText('Ana remoto')).toBeOnTheScreen();
  await act(async () => {
    resolveOld(remotePublicProfile);
  });
  await waitFor(() => expect(screen.queryByText('Vale remoto')).toBeNull());
  expect(screen.getByText('Ana remoto')).toBeOnTheScreen();
});

it('solo muestra la acción de enviar mensaje cuando hay handler', async () => {
  const onMessagePress = jest.fn();
  const rendered = await render(
    <PublicProfileModal
      member={member}
      visible
      onClose={jest.fn()}
      onAvatarPress={jest.fn()}
    />,
  );

  expect(
    screen.queryByRole('button', {name: 'Enviar mensaje a Vale Torres'}),
  ).toBeNull();

  await rendered.rerender(
    <PublicProfileModal
      member={member}
      visible
      onClose={jest.fn()}
      onAvatarPress={jest.fn()}
      onMessagePress={onMessagePress}
    />,
  );

  await fireEvent.press(
    screen.getByRole('button', {name: 'Enviar mensaje a Vale Torres'}),
  );
  expect(onMessagePress).toHaveBeenCalledTimes(1);
});

it('solo muestra llamar y videollamar cuando hay handlers, con la videollamada debajo de la llamada', async () => {
  const onCallPress = jest.fn();
  const onVideoCallPress = jest.fn();
  const rendered = await render(
    <PublicProfileModal
      member={member}
      visible
      onClose={jest.fn()}
      onAvatarPress={jest.fn()}
    />,
  );

  expect(
    screen.queryByRole('button', {name: 'Llamar a Vale Torres'}),
  ).toBeNull();
  expect(
    screen.queryByRole('button', {name: 'Videollamar a Vale Torres'}),
  ).toBeNull();

  await rendered.rerender(
    <PublicProfileModal
      member={member}
      visible
      onClose={jest.fn()}
      onAvatarPress={jest.fn()}
      onCallPress={onCallPress}
      onVideoCallPress={onVideoCallPress}
    />,
  );

  const labels = screen
    .getAllByRole('button')
    .map(button => button.props.accessibilityLabel);
  expect(labels.indexOf('Videollamar a Vale Torres')).toBe(
    labels.indexOf('Llamar a Vale Torres') + 1,
  );

  await fireEvent.press(
    screen.getByRole('button', {name: 'Llamar a Vale Torres'}),
  );
  await fireEvent.press(
    screen.getByRole('button', {name: 'Videollamar a Vale Torres'}),
  );

  expect(onCallPress).toHaveBeenCalledTimes(1);
  expect(onVideoCallPress).toHaveBeenCalledTimes(1);
});
