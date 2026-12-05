import React from 'react';
import {fireEvent, render, waitFor} from '@testing-library/react-native';

import type {
  MemberGroups,
  MessageAuthor,
  ServerDetail,
} from '../model/ServerModel';
import {ServerWorkspace} from '../view/ServerWorkspace';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';

const server: ServerDetail = {
  id: 'server-1',
  label: 'DC',
  color: '#3B82F6',
  ownerUsername: 'mateo',
  name: 'Devs Club',
  myPermissions: [],
  categories: [
    {
      id: 'general',
      title: 'General',
      index: 0,
      channels: [{id: 'frontend', name: 'frontend', kind: 'text', index: 0}],
    },
  ],
};

const messageAuthor: MessageAuthor = {
  authorId: 'u1',
  authorName: 'mateo',
  authorInitials: 'MA',
  authorColor: '#3B82F6',
  authorPhoto: null,
};

const memberGroups: MemberGroups = {online: [], roles: []};

/** Renderiza solo el panel de canales (`compactPane: 'list'`), que es donde vive la entrada. */
async function renderWorkspace(myPermissions: string[]) {
  const onOpenChannelSettings = jest.fn();
  const view = await render(
    <ProfileProvider repository={null}>
      <ServerWorkspace
        isCompact
        compactPane="list"
        activeServerId={server.id}
        serverDetail={{...server, myPermissions}}
        activeChannel={null}
        messages={[]}
        hasOlderMessages={false}
        loadingOlderMessages={false}
        onLoadOlderMessages={jest.fn()}
        draft=""
        memberGroups={memberGroups}
        selectedMemberId={null}
        membersVisible={false}
        muted={false}
        deafened={false}
        messageAuthor={messageAuthor}
        onSelectChannel={jest.fn()}
        onMoveChannel={jest.fn()}
        onMoveCategory={jest.fn()}
        onCreateChannel={jest.fn()}
        onCreateCategory={jest.fn()}
        onOpenServerSettings={jest.fn()}
        onOpenChannelSettings={onOpenChannelSettings}
        onSelectMember={jest.fn()}
        onBackToList={jest.fn()}
        onBackToContent={jest.fn()}
        onOpenProfile={jest.fn()}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
        onChangeDraft={jest.fn()}
        onSendMessage={jest.fn()}
        onEditMessage={jest.fn()}
        onDeleteMessage={jest.fn()}
        onReportMessage={jest.fn()}
        onToggleMembers={jest.fn()}
        onReorderingChange={jest.fn()}
      />
    </ProfileProvider>,
  );
  return {...view, onOpenChannelSettings};
}

describe('ServerWorkspace (entradas de configuración)', () => {
  it('ofrece el ajuste del canal cuando el usuario administra el canal', async () => {
    const {getByRole} = await renderWorkspace(['manage_channels']);

    await waitFor(() =>
      expect(
        getByRole('button', {name: 'Configurar canal frontend'}),
      ).toBeOnTheScreen(),
    );
  });

  it('oculta el ajuste del canal sin manage_channels ni manage_roles', async () => {
    const {queryByRole} = await renderWorkspace(['view_channels']);

    expect(
      queryByRole('button', {name: 'Configurar canal frontend'}),
    ).toBeNull();
  });

  it('oculta el ajuste del canal para un no miembro (permisos vacíos)', async () => {
    const {queryByRole} = await renderWorkspace([]);

    expect(
      queryByRole('button', {name: 'Configurar canal frontend'}),
    ).toBeNull();
  });

  it('mantiene la entrada a los ajustes del servidor para cualquier miembro', async () => {
    // Los ajustes del servidor sí se abren siempre: adentro cada pestaña se filtra con
    // `myPermissions` (p. ej. un miembro sin permisos ve solo Miembros e Invitaciones).
    const {getByRole} = await renderWorkspace([]);

    await fireEvent.press(getByRole('button', {name: 'Opciones de Devs Club'}));

    expect(
      getByRole('button', {name: 'Ajustes del servidor'}),
    ).toBeOnTheScreen();
  });
});
