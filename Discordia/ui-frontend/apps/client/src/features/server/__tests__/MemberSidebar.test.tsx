import type {UserProfileRepository} from '@discordia/design-system';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import {Store} from '../../../shared/repository/store';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import React from 'react';
import {StyleSheet} from 'react-native';
import {
  act,
  fireEvent,
  render,
  screen,
  userEvent,
  waitFor,
} from '@testing-library/react-native';

import {
  flattenMemberGroups,
  groupMembersByRole,
  type ServerMember,
  type ServerRoleRef,
} from '../model/ServerModel';
import {MemberSidebar} from '../view/MemberSidebar';

const members: ServerMember[] = [
  {
    id: 'vale',
    name: 'Vale Torres',
    initials: 'VT',
    color: '#EC4899',
    state: 'online',
  },
  {
    id: 'juli',
    name: 'Juli Gómez',
    initials: 'JG',
    color: '#3B82F6',
    state: 'hidden',
  },
  {
    id: 'mica',
    name: 'Mica Fernández',
    initials: 'MF',
    color: '#8B5CF6',
    state: 'idle',
    statusText: 'Ausente',
  },
];

describe('groupMembersByRole', () => {
  it('marca al propietario también dentro de una banda de rol', async () => {
    const withUsernames = members.map(member => ({
      ...member,
      username: member.id,
      roles: member.id === 'juli' ? ['Admin'] : [],
    }));
    const groups = groupMembersByRole(withUsernames, [
      {name: 'Admin', color: '#EF4444', position: 1},
    ]);
    await render(<MemberSidebar groups={groups} ownerUsername="juli" />);
    expect(screen.getByTestId('member-owner-juli')).toBeOnTheScreen();
    expect(screen.getByLabelText('Propietario del servidor')).toBeOnTheScreen();
    expect(screen.queryByTestId('member-owner-vale')).toBeNull();
    expect(screen.queryByTestId('member-owner-mica')).toBeNull();
  });

  it('agrupa online + ausentes como en línea y ordena por nombre cuando no hay roles', () => {
    const groups = groupMembersByRole(members);

    expect(groups.online.map(m => m.id)).toEqual(['juli', 'mica', 'vale']);
    expect(groups.roles).toEqual([]);
  });

  it('agrupa miembros bajo la banda de su rol de mayor jerarquía', () => {
    const serverRoles: ServerRoleRef[] = [
      {name: '@everyone', color: '#99AAB5', position: 0},
      {name: 'Admin', color: '#EF4444', position: 1},
      {name: 'Dev', color: '#3B82F6', position: 2},
    ];
    const membersWithRoles: ServerMember[] = [
      {...members[0]!, roles: ['@everyone', 'Dev', 'Admin']},
      {...members[1]!, roles: ['@everyone', 'Admin']},
      {...members[2]!, roles: ['@everyone']},
    ];

    const groups = groupMembersByRole(membersWithRoles, serverRoles);

    // `vale` tiene Dev (2) y Admin (1): manda Dev porque la jerarquía crece con `position`.
    // Las bandas salen en orden ascendente, así que Admin precede a Dev.
    expect(groups.roles).toEqual([
      {
        roleName: 'Admin',
        roleColor: '#EF4444',
        members: [expect.objectContaining({id: 'juli'})],
      },
      {
        roleName: 'Dev',
        roleColor: '#3B82F6',
        members: [expect.objectContaining({id: 'vale'})],
      },
    ]);
    expect(groups.online.map(m => m.id)).toEqual(['mica']);
  });

  it('aplana los miembros agrupados preservando el orden de visualización', () => {
    const groups = groupMembersByRole(members);
    const flattened = flattenMemberGroups(groups);

    expect(flattened.map(m => m.id)).toEqual(['juli', 'mica', 'vale']);
  });
});

describe('MemberSidebar', () => {
  it('oculta la barra nativa en la lista de miembros', async () => {
    await render(<MemberSidebar groups={groupMembersByRole(members)} />);

    expect(
      screen.getByTestId('member-list').props.showsVerticalScrollIndicator,
    ).toBe(false);
  });

  it('lista los miembros con el conteo de cada sección', async () => {
    await render(<MemberSidebar groups={groupMembersByRole(members)} />);

    expect(screen.getByText('EN LÍNEA — 3')).toBeTruthy();
    expect(screen.getByText('Vale Torres')).toBeTruthy();
    expect(screen.getByText('Juli Gómez')).toBeTruthy();
    expect(screen.getByText('Ausente')).toBeTruthy();
  });

  it('muestra la disponibilidad si el texto personalizado está vacío', async () => {
    const groups = groupMembersByRole([{...members[0]!, statusText: ''}]);
    await render(<MemberSidebar groups={groups} />);

    expect(screen.getByText('Vale Torres')).toBeTruthy();
    expect(screen.getByTestId('member-status-vale')).toHaveTextContent(
      'En línea',
    );
    expect(screen.queryByTestId('member-status-vale-surface')).toBeNull();
  });

  it('avisa qué miembro se seleccionó', async () => {
    const onSelectMember = jest.fn();
    await render(
      <MemberSidebar
        groups={groupMembersByRole(members)}
        onSelectMember={onSelectMember}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Miembro Vale Torres'}),
    );

    expect(onSelectMember).toHaveBeenCalledWith('vale');
  });

  it('expone el miembro activo como seleccionado', async () => {
    await render(
      <MemberSidebar
        groups={groupMembersByRole(members)}
        onSelectMember={jest.fn()}
        selectedMemberId="vale"
      />,
    );

    expect(
      screen.getByRole('button', {
        name: 'Miembro Vale Torres',
        selected: true,
      }),
    ).toBeTruthy();
  });

  it('usa la miniatura liviana del miembro en la fila', async () => {
    await render(
      <MemberSidebar
        groups={groupMembersByRole([{...members[0]!, photo: 'blob:tn-vale'}])}
      />,
    );

    expect(
      screen.getByTestId('member-avatar-image-vale-image').props.source,
    ).toEqual({uri: 'blob:tn-vale'});
  });

  it('ancla el indicador de presencia al borde inferior derecho del avatar', async () => {
    await render(
      <MemberSidebar
        groups={groupMembersByRole(members)}
        onSelectMember={jest.fn()}
      />,
    );

    expect(screen.getByTestId('member-state-vale').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          position: 'absolute',
          right: 0,
          bottom: 0,
        }),
        expect.objectContaining({width: 10, height: 10}),
      ]),
    );
    expect(screen.getByTestId('member-avatar-vale').props.style).toEqual(
      expect.objectContaining({position: 'relative'}),
    );
  });

  it('no confunde el texto personalizado con el color de presencia', async () => {
    const conStatusText: ServerMember = {
      ...members[0]!,
      statusText: 'No molestar',
    };
    await render(
      <MemberSidebar
        groups={groupMembersByRole([conStatusText])}
        onSelectMember={jest.fn()}
      />,
    );

    expect(screen.getByTestId('member-state-vale').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#3FB980'}),
      ]),
    );
  });

  it('usa rojo y la etiqueta No molestar cuando la disponibilidad está activa', async () => {
    const noMolestar: ServerMember = {
      ...members[0]!,
      state: 'do-not-disturb',
    };
    await render(
      <MemberSidebar
        groups={groupMembersByRole([noMolestar])}
        onSelectMember={jest.fn()}
      />,
    );

    expect(screen.getAllByText('No molestar').length).toBeGreaterThan(0);
    expect(screen.getByTestId('member-state-vale').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#F2495C'}),
      ]),
    );
    expect(screen.getByTestId('member-avatar-image-vale').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#F2495C'}),
      ]),
    );
  });

  it('filtra la lista por nombre sin perder los grupos por presencia', async () => {
    const user = userEvent.setup({delay: 0});
    await render(<MemberSidebar groups={groupMembersByRole(members)} />);

    await user.type(screen.getByTestId('member-search'), 'val');

    expect(screen.getByText('Vale Torres')).toBeTruthy();
    expect(screen.queryByText('Mica Fernández')).toBeNull();
    expect(screen.queryByText('Juli Gómez')).toBeNull();
    //mica era el único en línea aparte de Vale, así que la sección sigue viva.
    expect(screen.getByText('EN LÍNEA — 1')).toBeTruthy();
    expect(screen.queryByText(/DESCONECTADO/)).toBeNull();
  });

  it('busca también por el usuario del miembro', async () => {
    const user = userEvent.setup({delay: 0});
    await render(
      <MemberSidebar
        groups={groupMembersByRole([{...members[0]!, username: 'vale_dev'}])}
      />,
    );

    await user.type(screen.getByTestId('member-search'), '_dev');

    expect(screen.getByText('Vale Torres')).toBeTruthy();
  });

  it('avisa cuando la búsqueda no deja miembros', async () => {
    const user = userEvent.setup({delay: 0});
    await render(<MemberSidebar groups={groupMembersByRole(members)} />);

    await user.type(screen.getByTestId('member-search'), 'zzzz');

    expect(screen.getByText('Sin resultados')).toBeTruthy();
    expect(
      screen.getByText(
        'No se encontraron miembros que coincidan con la búsqueda.',
      ),
    ).toBeTruthy();
    expect(screen.queryByText(/EN LÍNEA/)).toBeNull();
  });

  it('muestra secciones de roles con su encabezado en color y descarta bandas vacías al filtrar', async () => {
    const user = userEvent.setup({delay: 0});
    const serverRoles: ServerRoleRef[] = [
      {name: 'Admin', color: '#EF4444', position: 1},
    ];
    const groups = groupMembersByRole(
      [
        {...members[0]!, roles: ['Admin']},
        {...members[2]!, roles: []},
      ],
      serverRoles,
    );

    await render(<MemberSidebar groups={groups} />);

    expect(screen.getByText('ADMIN — 1')).toBeTruthy();
    expect(
      StyleSheet.flatten(screen.getByTestId('member-role-Admin').props.style),
    ).toMatchObject({color: '#EF4444'});

    await user.type(screen.getByTestId('member-search'), 'mica');
    expect(screen.queryByText(/ADMIN/)).toBeNull();
    expect(screen.getByText('Mica Fernández')).toBeTruthy();
  });
});

it('actualiza una fila y su búsqueda cuando llega el resumen remoto después de renderizar', async () => {
  const store = new Store<CachedPublicProfile, unknown>();
  const publicProfiles = {
    summaryFor: () => ({store}),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
  } as unknown as PublicProfileRepository;
  const member = {...members[0]!, username: 'vale'};
  await render(
    <ProfileProvider repository={null} publicProfiles={publicProfiles}>
      <MemberSidebar groups={{online: [member], roles: []}} />
    </ProfileProvider>,
  );
  expect(screen.getByText('Vale Torres')).toBeOnTheScreen();
  await act(async () =>
    store.pushValue({
      username: 'vale',
      profileId: 'profile-vale',
      alias: 'Alias remoto',
      description: '',
      state: 'idle',
      statusText: '',
      createdAt: '2024-01-01',
      fallbackColor: '#123456',
      avatarUploadId: 'upload-new',
      avatarCrop: null,
      thumbnailUri: 'blob:tn-vale',
    }),
  );
  expect(screen.getByText('Alias remoto')).toBeOnTheScreen();
  await fireEvent.changeText(screen.getByTestId('member-search'), 'remoto');
  expect(screen.getByText('Alias remoto')).toBeOnTheScreen();
  expect(
    screen.getByTestId('member-avatar-image-' + member.id + '-image').props
      .source,
  ).toEqual({uri: 'blob:tn-vale'});
});

it('mantiene la fila como skeleton hasta resolver el perfil y ofrece fallback ante error', async () => {
  const store = new Store<CachedPublicProfile, unknown>();
  const publicProfiles = {
    summaryFor: () => ({store}),
  } as unknown as PublicProfileRepository;
  const member = {
    ...members[0]!,
    username: 'vale',
    name: 'vale',
    profileStatus: 'loading' as const,
  };
  await render(
    <ProfileProvider repository={null} publicProfiles={publicProfiles}>
      <MemberSidebar groups={{online: [member], roles: []}} />
    </ProfileProvider>,
  );
  expect(screen.getByTestId('member-skeleton-vale')).toBeOnTheScreen();
  await act(async () => store.pushError(new Error('offline')));
  expect(screen.queryByTestId('member-skeleton-vale')).toBeNull();
  expect(screen.getByText('vale')).toBeOnTheScreen();
  expect(screen.getByText('Perfil no disponible')).toBeOnTheScreen();
});

it('al recargar muestra la fila propia con la caché de sesión sin esperar el perfil completo', async () => {
  const own = {
    username: 'vale',
    alias: 'Vale cacheada',
    description: '',
    state: 'online' as const,
    fallbackColor: '#123456',
    photo: 'memory:own-avatar',
  };
  const ownRepository = {
    getCompactProfile: jest.fn().mockResolvedValue(own),
    getUserProfile: jest.fn().mockReturnValue(new Promise(() => {})),
  } as unknown as UserProfileRepository;
  const member = {
    ...members[0]!,
    username: 'vale',
    name: 'vale',
    profileStatus: 'loading' as const,
  };
  await render(
    <ProfileProvider repository={ownRepository}>
      <MemberSidebar groups={{online: [member], roles: []}} />
    </ProfileProvider>,
  );
  await waitFor(() =>
    expect(screen.getByText('Vale cacheada')).toBeOnTheScreen(),
  );
  expect(screen.queryByTestId('member-skeleton-vale')).toBeNull();
  expect(
    screen.getByTestId('member-avatar-image-vale-image').props.source,
  ).toEqual({uri: 'memory:own-avatar'});
  expect(ownRepository.getUserProfile).toHaveBeenCalledTimes(1);
});
