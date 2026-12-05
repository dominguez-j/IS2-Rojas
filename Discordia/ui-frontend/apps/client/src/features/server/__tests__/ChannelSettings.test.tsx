import React from 'react';
import {
  render,
  screen,
  fireEvent,
  waitFor,
} from '@testing-library/react-native';

import {EditChannelContent} from '../view/components/EditChannelContent';
import {ChannelPermissionsContent} from '../view/components/ChannelPermissionsContent';
import {DeleteChannelContent} from '../view/components/DeleteChannelContent';
import {ToastProvider} from '@discordia/design-system';
import type {Channel} from '../model/ServerModel';
import type {Role} from '../../roles/model/RoleModel';

const channel: Channel = {
  id: 'ch1',
  name: 'general',
  kind: 'text',
  index: 0,
  topic: 'Charla general',
};

const moderator: Role = {
  roleId: 2,
  name: 'Moderadores',
  color: '#F2495C',
  position: 1,
  permissions: ['view_channels', 'send_messages'],
};

describe('EditChannelContent', () => {
  it('guarda nombre y tema recortados', async () => {
    const onSave = jest.fn().mockResolvedValue(undefined);
    await render(
      <EditChannelContent channel={channel} isSaving={false} onSave={onSave} />,
    );

    await fireEvent.changeText(
      screen.getByTestId('channel-name-input'),
      '  anuncios  ',
    );
    await fireEvent.changeText(
      screen.getByTestId('channel-topic-input'),
      'Noticias del equipo',
    );
    await fireEvent.press(screen.getByTestId('save-channel-button'));

    expect(onSave).toHaveBeenCalledWith(
      'ch1',
      'anuncios',
      'Noticias del equipo',
    );
  });

  it('no guarda con el nombre vacío y muestra el error', async () => {
    const onSave = jest.fn().mockResolvedValue(undefined);
    await render(
      <EditChannelContent channel={channel} isSaving={false} onSave={onSave} />,
    );

    await fireEvent.changeText(screen.getByTestId('channel-name-input'), '');
    await fireEvent.press(screen.getByTestId('save-channel-button'));

    expect(onSave).not.toHaveBeenCalled();
    expect(
      screen.getByText('El nombre no puede estar vacío'),
    ).toBeOnTheScreen();
  });

  it('cancelar restaura el nombre original', async () => {
    const onSave = jest.fn().mockResolvedValue(undefined);
    await render(
      <EditChannelContent channel={channel} isSaving={false} onSave={onSave} />,
    );

    await fireEvent.changeText(
      screen.getByTestId('channel-name-input'),
      'borrador',
    );
    await fireEvent.press(screen.getByText('Cancelar'));

    expect(screen.getByTestId('channel-name-input').props.value).toBe(
      'general',
    );
    expect(onSave).not.toHaveBeenCalled();
  });
});

describe('ChannelPermissionsContent', () => {
  it('precarga los permisos del primer rol y guarda la sobrescritura', async () => {
    const onOverridePermissions = jest.fn().mockResolvedValue(undefined);
    const onLoadPermissions = jest.fn().mockResolvedValue({
      channelId: 'ch1',
      roleId: 2,
      permissions: ['view_channels', 'send_messages'],
    });
    await render(
      <ToastProvider>
        <ChannelPermissionsContent
          channel={channel}
          roles={[moderator]}
          isSaving={false}
          onLoadPermissions={onLoadPermissions}
          onOverridePermissions={onOverridePermissions}
        />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(screen.getByTestId('save-role-permissions-button')).toBeEnabled(),
    );
    expect(
      screen.getByTestId('permission-toggle-view_channels').props
        .accessibilityState.checked,
    ).toBe(true);
    expect(
      screen.getByTestId('permission-toggle-manage_channels').props
        .accessibilityState.checked,
    ).toBe(false);

    await fireEvent.press(
      screen.getByTestId('permission-toggle-manage_channels'),
    );
    await fireEvent.press(screen.getByTestId('save-role-permissions-button'));

    expect(onOverridePermissions).toHaveBeenCalledWith(
      'ch1',
      2,
      expect.arrayContaining([
        'view_channels',
        'send_messages',
        'manage_channels',
      ]),
    );
  });

  it('en un canal de voz no ofrece los permisos de mensajes y no los guarda', async () => {
    const onOverridePermissions = jest.fn().mockResolvedValue(undefined);
    // Una sobrescritura anterior puede tener permisos de mensajes en el canal de voz.
    const onLoadPermissions = jest.fn().mockResolvedValue({
      channelId: 'voz',
      roleId: 2,
      permissions: ['view_channels', 'connect', 'send_messages'],
    });
    await render(
      <ToastProvider>
        <ChannelPermissionsContent
          channel={{...channel, id: 'voz', kind: 'voice'}}
          roles={[moderator]}
          isSaving={false}
          onLoadPermissions={onLoadPermissions}
          onOverridePermissions={onOverridePermissions}
        />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(screen.getByTestId('save-role-permissions-button')).toBeEnabled(),
    );
    for (const permission of [
      'send_messages',
      'add_reactions',
      'manage_messages',
      'mention_everyone',
    ]) {
      expect(
        screen.queryByTestId(`permission-toggle-${permission}`),
      ).toBeNull();
    }
    expect(screen.getByTestId('permission-toggle-connect')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('save-role-permissions-button'));

    expect(onOverridePermissions).toHaveBeenCalledWith('voz', 2, [
      'view_channels',
      'connect',
    ]);
  });

  it('al cambiar de rol vuelve a pedir los permisos vigentes al backend', async () => {
    const guests: Role = {
      roleId: 3,
      name: 'Invitados',
      color: '#3BA55D',
      position: 2,
      permissions: ['view_channels'],
    };
    const permissionsByRole: Record<number, string[]> = {
      2: ['view_channels', 'send_messages'],
      3: ['view_channels'],
    };
    const onLoadPermissions = jest
      .fn()
      .mockImplementation((channelId: string, roleId: number) =>
        Promise.resolve({
          channelId,
          roleId,
          permissions: permissionsByRole[roleId],
        }),
      );
    await render(
      <ToastProvider>
        <ChannelPermissionsContent
          channel={channel}
          roles={[moderator, guests]}
          isSaving={false}
          onLoadPermissions={onLoadPermissions}
          onOverridePermissions={jest.fn()}
        />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('permission-toggle-send_messages').props
          .accessibilityState.checked,
      ).toBe(true),
    );

    await fireEvent.press(screen.getByTestId('role-selector-3'));

    await waitFor(() =>
      expect(
        screen.getByTestId('permission-toggle-send_messages').props
          .accessibilityState.checked,
      ).toBe(false),
    );
    expect(onLoadPermissions).toHaveBeenCalledWith('ch1', 3);
  });

  it('si falla la carga no deja guardar el set vacío y permite reintentar', async () => {
    // Guardar [] reemplazaría la sobrescritura del canal por una que le niega todo al rol.
    const onOverridePermissions = jest.fn().mockResolvedValue(undefined);
    const onLoadPermissions = jest
      .fn()
      .mockRejectedValueOnce(new Error('boom'))
      .mockResolvedValueOnce({
        channelId: 'ch1',
        roleId: 2,
        permissions: ['view_channels', 'send_messages'],
      });
    await render(
      <ToastProvider>
        <ChannelPermissionsContent
          channel={channel}
          roles={[moderator]}
          isSaving={false}
          onLoadPermissions={onLoadPermissions}
          onOverridePermissions={onOverridePermissions}
        />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('channel-permissions-load-error'),
      ).toBeOnTheScreen(),
    );
    expect(screen.queryByTestId('permission-toggle-view_channels')).toBeNull();
    expect(screen.getByTestId('save-role-permissions-button')).toBeDisabled();
    await fireEvent.press(screen.getByTestId('save-role-permissions-button'));
    expect(onOverridePermissions).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByTestId('channel-permissions-retry'));

    await waitFor(() =>
      expect(screen.getByTestId('save-role-permissions-button')).toBeEnabled(),
    );
    expect(onLoadPermissions).toHaveBeenCalledTimes(2);
    expect(
      screen.getByTestId('permission-toggle-view_channels').props
        .accessibilityState.checked,
    ).toBe(true);
  });

  it('sin roles no deja guardar', async () => {
    const onOverridePermissions = jest.fn().mockResolvedValue(undefined);
    await render(
      <ToastProvider>
        <ChannelPermissionsContent
          channel={channel}
          roles={[]}
          isSaving={false}
          onLoadPermissions={jest.fn()}
          onOverridePermissions={onOverridePermissions}
        />
      </ToastProvider>,
    );

    expect(
      screen.getByText('No hay roles configurados en este servidor.'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('save-role-permissions-button')).toBeDisabled();

    await fireEvent.press(screen.getByTestId('save-role-permissions-button'));
    expect(onOverridePermissions).not.toHaveBeenCalled();
  });
});

describe('DeleteChannelContent', () => {
  it('no deja confirmar sin escribir el nombre exacto del canal', async () => {
    const onConfirm = jest.fn();
    await render(
      <DeleteChannelContent
        channel={channel}
        isDeleting={false}
        onConfirm={onConfirm}
      />,
    );

    expect(screen.getByTestId('delete-channel-button')).toBeDisabled();

    await fireEvent.changeText(
      screen.getByTestId('channel-delete-confirm-input'),
      'otro',
    );
    expect(screen.getByText('El nombre no coincide')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('delete-channel-button'));
    expect(onConfirm).not.toHaveBeenCalled();
  });

  it('confirma al escribir el nombre exacto', async () => {
    const onConfirm = jest.fn();
    await render(
      <DeleteChannelContent
        channel={channel}
        isDeleting={false}
        onConfirm={onConfirm}
      />,
    );

    await fireEvent.changeText(
      screen.getByTestId('channel-delete-confirm-input'),
      'general',
    );
    await fireEvent.press(screen.getByTestId('delete-channel-button'));

    expect(onConfirm).toHaveBeenCalledTimes(1);
  });
});
