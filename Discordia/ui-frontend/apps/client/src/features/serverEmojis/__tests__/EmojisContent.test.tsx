import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import {ServerEmojiError} from '../model/ServerEmojiErrors';
import type {
  EmojiUploadFile,
  PickEmojiImageResult,
  ServerEmoji,
  ServerEmojiCatalog,
} from '../model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../model/ServerEmojiRepository';
import {EmojisContent} from '../view/EmojisContent';

const PARTY: ServerEmoji = {
  id: 'e-1',
  name: 'party',
  imageUrl: 'https://cdn/party.png',
  available: true,
  status: 'AVAILABLE',
  rejectionReason: null,
};
const OLD: ServerEmoji = {
  id: 'e-2',
  name: 'old',
  imageUrl: 'https://cdn/old.png',
  available: false,
  status: 'AVAILABLE',
  rejectionReason: null,
};
const CAT_PENDING: ServerEmoji = {
  id: 'e-3',
  name: 'cat',
  imageUrl: null,
  available: false,
  status: 'PENDING',
  rejectionReason: null,
};
const FILE: EmojiUploadFile = {
  uri: 'file:///cat.gif',
  fileName: 'cat.gif',
  mimeType: 'image/gif',
  sizeBytes: 2048,
  blob: new Blob(['x'], {type: 'image/gif'}),
};

function repositoryMock(
  catalog: ServerEmojiCatalog,
): jest.Mocked<ServerEmojiRepository> {
  return {
    listEmojis: jest.fn().mockResolvedValue(catalog),
    uploadEmoji: jest.fn().mockResolvedValue(CAT_PENDING),
    deleteEmoji: jest.fn().mockResolvedValue(undefined),
  };
}

async function renderContent(
  catalog: ServerEmojiCatalog,
  pickImage: () => Promise<PickEmojiImageResult> = async () => ({
    ok: true,
    file: FILE,
  }),
) {
  const repository = repositoryMock(catalog);
  await render(
    <ToastProvider>
      <EmojisContent
        serverId="server-1"
        repository={repository}
        pickImage={pickImage}
        pollMs={60_000}
        testID="settings-emojis-content"
      />
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('emojis-capacity')).toBeOnTheScreen(),
  );
  return repository;
}

describe('EmojisContent (ajustes → emojis)', () => {
  it('muestra a cualquier miembro los emojis vigentes y la capacidad, sin poder gestionarlos', async () => {
    await renderContent({
      emojis: [PARTY, OLD],
      used: 1,
      capacity: 50,
      canManage: false,
    });

    expect(screen.getByText('1 DE 50 LUGARES USADOS')).toBeOnTheScreen();
    expect(screen.getByTestId('emoji-row-party')).toBeOnTheScreen();
    expect(screen.queryByTestId('emoji-row-old')).toBeNull();
    expect(screen.queryByTestId('emoji-upload-form')).toBeNull();
    expect(screen.queryByTestId('emoji-delete-party')).toBeNull();
  });

  it('sube un emoji y lo muestra procesando hasta que se valide', async () => {
    const repository = await renderContent({
      emojis: [PARTY],
      used: 1,
      capacity: 50,
      canManage: true,
    });

    fireEvent.press(screen.getByTestId('emoji-pick-image'));
    await waitFor(() =>
      expect(screen.getByTestId('emoji-name-input')).toHaveDisplayValue('cat'),
    );
    fireEvent.press(screen.getByTestId('emoji-upload-submit'));

    await waitFor(() =>
      expect(screen.getByTestId('emoji-pending-cat')).toBeOnTheScreen(),
    );
    expect(repository.uploadEmoji).toHaveBeenCalledWith(
      'server-1',
      'cat',
      FILE,
    );
    expect(
      screen.getByText('Emoji :cat: subido. Lo estamos revisando.'),
    ).toBeOnTheScreen();
    expect(screen.getByText('2 DE 50 LUGARES USADOS')).toBeOnTheScreen();
  });

  it('muestra el motivo de los emojis rechazados', async () => {
    await renderContent({
      emojis: [
        {
          ...CAT_PENDING,
          status: 'REJECTED',
          rejectionReason: 'SIZE_OUT_OF_RANGE',
        },
      ],
      used: 0,
      capacity: 50,
      canManage: true,
    });

    expect(
      screen.getByText('Rechazado: la imagen pesa más de 5 MB'),
    ).toBeOnTheScreen();
  });

  it('muestra como procesando los emojis que siguen pendientes', async () => {
    await renderContent({
      emojis: [CAT_PENDING],
      used: 1,
      capacity: 50,
      canManage: true,
    });

    expect(screen.getByTestId('emoji-pending-cat')).toBeOnTheScreen();
    expect(screen.queryByTestId('emoji-delete-cat')).toBeNull();
  });

  it('muestra el motivo cuando el servidor rechaza la carga', async () => {
    const repository = await renderContent({
      emojis: [],
      used: 0,
      capacity: 50,
      canManage: true,
    });
    repository.uploadEmoji.mockRejectedValue(
      new ServerEmojiError('La imagen debe pesar como máximo 5 MB.'),
    );

    fireEvent.press(screen.getByTestId('emoji-pick-image'));
    await waitFor(() =>
      expect(screen.getByTestId('emoji-name-input')).toHaveDisplayValue('cat'),
    );
    fireEvent.press(screen.getByTestId('emoji-upload-submit'));

    await waitFor(() =>
      expect(
        screen.getByText('La imagen debe pesar como máximo 5 MB.'),
      ).toBeOnTheScreen(),
    );
    expect(screen.queryByTestId('emoji-row-cat')).toBeNull();
  });

  it('avisa cuando el archivo elegido no es un formato permitido', async () => {
    await renderContent(
      {emojis: [], used: 0, capacity: 50, canManage: true},
      async () => ({
        ok: false,
        reason: 'unsupported-format',
      }),
    );

    fireEvent.press(screen.getByTestId('emoji-pick-image'));

    await waitFor(() =>
      expect(
        screen.getByText(
          'El archivo tiene que ser una imagen PNG, WebP o GIF.',
        ),
      ).toBeOnTheScreen(),
    );
  });

  it('bloquea la carga cuando no quedan lugares', async () => {
    await renderContent({
      emojis: [PARTY],
      used: 1,
      capacity: 1,
      canManage: true,
    });

    expect(screen.getByTestId('emojis-full')).toBeOnTheScreen();
    expect(screen.getByTestId('emoji-upload-submit')).toBeDisabled();
  });

  it('elimina un emoji después de confirmarlo en la fila', async () => {
    const repository = await renderContent({
      emojis: [PARTY],
      used: 1,
      capacity: 50,
      canManage: true,
    });

    fireEvent.press(screen.getByTestId('emoji-delete-party'));
    expect(repository.deleteEmoji).not.toHaveBeenCalled();
    fireEvent.press(await screen.findByTestId('emoji-delete-confirm-party'));

    await waitFor(() =>
      expect(screen.queryByTestId('emoji-row-party')).toBeNull(),
    );
    expect(repository.deleteEmoji).toHaveBeenCalledWith('server-1', 'e-1');
    expect(screen.getByText('0 DE 50 LUGARES USADOS')).toBeOnTheScreen();
  });
});
