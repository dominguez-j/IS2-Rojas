import React from 'react';
import {
  render,
  screen,
  fireEvent,
  waitFor,
} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {pickAvatarImage} from '../../../../../../packages/design-system/src/components/user/pickAvatarImage';
import {EditServerContent} from '../view/components/EditServerContent';

import type {ServerDetail} from '../model/ServerModel';
import type {Role} from '../../roles/model/RoleModel';

jest.mock(
  '../../../../../../packages/design-system/src/components/user/pickAvatarImage',
  () => ({
    pickAvatarImage: jest.fn(),
  }),
);

const server: ServerDetail = {
  id: 's1',
  name: 'Gaming',
  label: 'G',
  color: '#2DD4A8',
  ownerUsername: 'mateo',
  myPermissions: [],
  categories: [],
};

const everyone: Role = {
  roleId: 1,
  name: '@everyone',
  color: '#99AAB5',
  position: 0,
  permissions: ['view_channels', 'send_messages'],
};

const moderator: Role = {
  roleId: 2,
  name: 'Moderadores',
  color: '#F2495C',
  position: 1,
  permissions: ['view_channels', 'send_messages'],
};

const DIVIDER = '#2A2C36';
const ACCENT = '#2DD4A8';
const DANGER = '#F2495C';

const INPUT = 'text-input-name-edit-server';

/** Borde del shell que envuelve el TextInput: input → caja → shell. */
function inputBorder(): string {
  const shell = screen.getByTestId(INPUT).parent?.parent;
  if (!shell) {
    throw new Error('No se encontró el shell del input');
  }
  return StyleSheet.flatten(shell.props.style).borderColor as string;
}

describe('EditServerContent', () => {
  it('despinta el borde al hacer click afuera después de escribir y validar', async () => {
    await render(
      <EditServerContent
        server={server}
        isSaving={false}
        onSave={async () => true}
      />,
    );

    const input = screen.getByTestId(INPUT);

    await fireEvent(input, 'focus');
    expect(inputBorder()).toBe(ACCENT);

    await fireEvent.changeText(input, 'Gaming 2');
    await fireEvent(input, 'blur');
    expect(inputBorder()).toBe(DIVIDER);
  });

  it('mantiene el borde rojo sin foco cuando el campo quedó inválido', async () => {
    await render(
      <EditServerContent
        server={server}
        isSaving={false}
        onSave={async () => true}
      />,
    );

    const input = screen.getByTestId(INPUT);

    await fireEvent.changeText(input, '');
    await fireEvent(input, 'blur');

    expect(inputBorder()).toBe(DANGER);
  });

  describe('rol por defecto', () => {
    const EVERYONE_OPTION = 'default-role-option-none';

    const option = (roleId: number) => `default-role-option-${roleId}`;

    const isSelected = (testID: string) =>
      screen.getByTestId(testID).props.accessibilityState?.selected === true;

    it('no ofrece @everyone entre los roles extra, que ya recibe todo miembro', async () => {
      await render(
        <EditServerContent
          server={server}
          isSaving={false}
          onSave={async () => true}
          roles={[everyone, moderator]}
        />,
      );

      expect(screen.queryByTestId(option(everyone.roleId))).toBeNull();
      expect(screen.getByTestId(option(moderator.roleId))).toBeTruthy();
    });

    it('deja @everyone tildado cuando el servidor no tiene rol extra', async () => {
      // @everyone es el rol por defecto de fábrica y el backend siempre lo guarda:
      // mostrarlo como la opción base evita el "sin rol por defecto", que ya no existe.
      await render(
        <EditServerContent
          server={{...server, defaultRoleId: everyone.roleId}}
          isSaving={false}
          onSave={async () => true}
          roles={[everyone, moderator]}
        />,
      );

      expect(isSelected(EVERYONE_OPTION)).toBe(true);
      expect(isSelected(option(moderator.roleId))).toBe(false);
    });

    it('mantiene @everyone al guardar sin tocar otro campo', async () => {
      const onSave = jest.fn().mockResolvedValue(true);

      await render(
        <EditServerContent
          server={{...server, defaultRoleId: everyone.roleId}}
          isSaving={false}
          onSave={onSave}
          roles={[everyone, moderator]}
        />,
      );

      await fireEvent.press(screen.getByTestId('settings-save-button'));

      // 0 le dice al backend que vuelva a @everyone, en vez de dejar el rol sin definir.
      expect(onSave).toHaveBeenCalledWith(
        expect.objectContaining({defaultRoleId: 0}),
      );
    });

    it('vuelve a @everyone cuando se saca el rol extra', async () => {
      const onSave = jest.fn().mockResolvedValue(true);

      await render(
        <EditServerContent
          server={{...server, defaultRoleId: moderator.roleId}}
          isSaving={false}
          onSave={onSave}
          roles={[everyone, moderator]}
        />,
      );

      await fireEvent.press(screen.getByTestId(EVERYONE_OPTION));
      await fireEvent.press(screen.getByTestId('settings-save-button'));

      expect(onSave).toHaveBeenCalledWith(
        expect.objectContaining({defaultRoleId: 0}),
      );
    });

    it('guarda el rol extra elegido', async () => {
      const onSave = jest.fn().mockResolvedValue(true);

      await render(
        <EditServerContent
          server={server}
          isSaving={false}
          onSave={onSave}
          roles={[everyone, moderator]}
        />,
      );

      await fireEvent.press(screen.getByTestId(option(moderator.roleId)));
      await fireEvent.press(screen.getByTestId('settings-save-button'));

      expect(onSave).toHaveBeenCalledWith(
        expect.objectContaining({defaultRoleId: moderator.roleId}),
      );
    });

    it('muestra el selector aunque el servidor no tenga roles extra', async () => {
      await render(
        <EditServerContent
          server={server}
          isSaving={false}
          onSave={async () => true}
          roles={[everyone]}
        />,
      );

      expect(screen.getByTestId(EVERYONE_OPTION)).toBeOnTheScreen();
      expect(
        screen.getByText(/Crealos en Administrar roles/),
      ).toBeOnTheScreen();
    });
  });

  describe('click en el contenedor (web)', () => {
    const CONTENT = 'settings-edit-content';
    const activeElement = {blur: jest.fn()};

    beforeEach(() => {
      activeElement.blur.mockClear();
      // Jest corre sin DOM: se simula el único dato que lee el handler del
      // contenedor, el elemento activo que hay que desenfocar.
      Object.defineProperty(globalThis, 'document', {
        configurable: true,
        value: {activeElement},
      });
    });

    afterEach(() => {
      Reflect.deleteProperty(globalThis, 'document');
    });

    function renderContent() {
      return render(
        <EditServerContent
          server={server}
          isSaving={false}
          onSave={async () => true}
          testID={CONTENT}
        />,
      );
    }

    it('desenfoca al presionar, antes de que el navegador enfoque el input', async () => {
      await renderContent();

      await fireEvent(screen.getByTestId(CONTENT), 'pressIn');

      expect(activeElement.blur).toHaveBeenCalledTimes(1);
    });

    it('no desenfoca al soltar el click, si no habría que mantener apretado para escribir', async () => {
      await renderContent();

      await fireEvent(screen.getByTestId(CONTENT), 'press');

      expect(activeElement.blur).not.toHaveBeenCalled();
    });
  });
});

describe('EditServerContent · ícono', () => {
  const crop = {
    width: 400,
    height: 200,
    centerX: 5000,
    centerY: 5000,
    radius: 10000,
  };
  const icon = {
    serverId: 's1',
    uploadId: 'u-1',
    imageUrl: 'https://signed/original',
    thumbnailUrl: 'https://signed/thumb',
    crop,
    expiresAt: Date.now() + 3_600_000,
  };

  beforeEach(() => {
    jest.mocked(pickAvatarImage).mockReset();
  });

  async function openMenu() {
    await fireEvent.press(
      screen.getByRole('button', {name: 'Cambiar imagen de perfil'}),
    );
  }

  it('recorta la imagen elegida y la manda al guardar', async () => {
    const blob = new Blob(['png'], {type: 'image/png'});
    jest.mocked(pickAvatarImage).mockResolvedValueOnce({
      ok: true,
      image: {
        uri: 'file:///icon.png',
        fileName: 'icon.png',
        mimeType: 'image/png',
        blob,
        width: 400,
        height: 200,
      },
    });
    const onSave = jest.fn().mockResolvedValue(true);
    await render(
      <EditServerContent server={server} isSaving={false} onSave={onSave} />,
    );

    await openMenu();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Elegir foto de perfil'}),
    );
    await fireEvent.press(
      await screen.findByRole('button', {name: 'Recortar'}),
    );
    await fireEvent.press(screen.getByTestId('settings-save-button'));

    await waitFor(() =>
      expect(onSave).toHaveBeenCalledWith(
        expect.objectContaining({
          iconChange: {
            kind: 'upload',
            image: {
              mimeType: 'image/png',
              blob,
              crop: expect.objectContaining({width: 400, height: 200}),
            },
          },
        }),
      ),
    );
  });

  it('no manda el archivo si se cancela el recorte', async () => {
    jest.mocked(pickAvatarImage).mockResolvedValueOnce({
      ok: true,
      image: {
        uri: 'file:///icon.png',
        fileName: 'icon.png',
        mimeType: 'image/png',
        blob: new Blob(['x']),
        width: 10,
        height: 10,
      },
    });
    const onSave = jest.fn().mockResolvedValue(true);
    await render(
      <EditServerContent server={server} isSaving={false} onSave={onSave} />,
    );

    await openMenu();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Elegir foto de perfil'}),
    );
    await fireEvent.press(
      await screen.findByRole('button', {name: 'Cancelar recorte'}),
    );
    await fireEvent.press(screen.getByTestId('settings-save-button'));

    await waitFor(() =>
      expect(onSave).toHaveBeenCalledWith(
        expect.objectContaining({iconChange: undefined}),
      ),
    );
  });

  it('ajusta el recorte del ícono vigente o lo quita', async () => {
    const onSave = jest.fn().mockResolvedValue(true);
    await render(
      <EditServerContent
        server={server}
        isSaving={false}
        onSave={onSave}
        icon={icon}
      />,
    );

    await openMenu();
    await fireEvent.press(screen.getByTestId('server-icon-edit-crop'));
    await fireEvent.press(await screen.findByRole('button', {name: 'Acercar'}));
    await fireEvent.press(screen.getByRole('button', {name: 'Recortar'}));
    await fireEvent.press(screen.getByTestId('settings-save-button'));

    await waitFor(() =>
      expect(onSave).toHaveBeenLastCalledWith(
        expect.objectContaining({
          iconChange: {
            kind: 'crop',
            uploadId: 'u-1',
            crop: expect.objectContaining({width: 400}),
          },
        }),
      ),
    );
    const sent = onSave.mock.lastCall?.[0].iconChange.crop;
    expect(sent.radius).toBeLessThan(10000);

    await openMenu();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Eliminar foto de perfil'}),
    );
    await fireEvent.press(screen.getByTestId('settings-save-button'));

    await waitFor(() =>
      expect(onSave).toHaveBeenLastCalledWith(
        expect.objectContaining({iconChange: {kind: 'remove'}}),
      ),
    );
  });

  it('avisa si la imagen elegida no es un formato permitido', async () => {
    jest
      .mocked(pickAvatarImage)
      .mockResolvedValueOnce({ok: false, reason: 'unsupported-format'});
    await render(
      <EditServerContent
        server={server}
        isSaving={false}
        onSave={async () => true}
      />,
    );

    await openMenu();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Elegir foto de perfil'}),
    );

    expect(
      await screen.findByText('Solo se permiten imágenes PNG, JPG o WEBP.'),
    ).toBeOnTheScreen();
  });
});
