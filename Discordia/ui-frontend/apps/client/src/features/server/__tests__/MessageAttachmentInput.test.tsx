import {act} from 'react';
import {getDocumentAsync, type DocumentPickerAsset} from 'expo-document-picker';
import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {MessageInput} from '../view/MessageInput';
import {
  MAX_ATTACHMENT_SIZE_BYTES,
  validateAttachment,
} from '../../../shared/hooks/useAttachmentPicker';

jest.mock('expo-document-picker', () => ({getDocumentAsync: jest.fn()}));

const picker = jest.mocked(getDocumentAsync);
const file: DocumentPickerAsset = {
  name: 'informe.pdf',
  uri: 'file:///informe.pdf',
  size: MAX_ATTACHMENT_SIZE_BYTES,
  lastModified: 0,
};

beforeEach(() => picker.mockReset());
afterEach(() => jest.useRealTimers());

async function finishValidation() {
  await act(async () => {
    jest.runOnlyPendingTimers();
  });
}

it('valida tamaño en bytes y nombre con los límites del contrato', () => {
  expect(validateAttachment({...file, size: 1})).toEqual([]);
  expect(validateAttachment(file)).toEqual([]);
  expect(
    validateAttachment({...file, size: MAX_ATTACHMENT_SIZE_BYTES + 1}),
  ).toEqual(['El archivo debe pesar como máximo 30 MB.']);
  expect(validateAttachment({...file, size: 0})).toEqual([
    'El archivo está vacío.',
  ]);
  expect(validateAttachment({...file, size: undefined})).toEqual([
    'No se pudo verificar el tamaño del archivo.',
  ]);
  expect(validateAttachment({...file, name: '🌿'.repeat(255)})).toEqual([]);
  for (const name of [
    '',
    '   ',
    'a'.repeat(256),
    'dir/file.pdf',
    'dir\\file.pdf',
    'a\u0000b',
  ]) {
    expect(validateAttachment({...file, name})).toEqual([
      'El nombre del archivo no es válido.',
    ]);
  }
});

it('selecciona un archivo, conserva el borrador al cancelar y permite quitarlo', async () => {
  jest.useFakeTimers();
  const onSubmit = jest.fn();
  const onChangeText = jest.fn();
  picker
    .mockResolvedValueOnce({canceled: false, assets: [file]})
    .mockResolvedValueOnce({canceled: true, assets: null});
  await render(
    <MessageInput
      value="hola"
      onChangeText={onChangeText}
      onSubmit={onSubmit}
    />,
  );

  const clip = screen.getByRole('button', {name: 'Adjuntar archivo'});
  await fireEvent.press(clip);
  expect(picker).toHaveBeenCalledWith(
    expect.objectContaining({
      type: '*/*',
      multiple: false,
      base64: false,
    }),
  );
  await finishValidation();
  expect(
    screen.getByText('El envío de archivos aún no está disponible.'),
  ).toBeOnTheScreen();
  expect(screen.getByText(file.name)).toBeOnTheScreen();
  expect(screen.getByRole('button', {name: 'Enviar mensaje'})).toBeDisabled();

  await fireEvent.press(clip);
  expect(screen.getByText(file.name)).toBeOnTheScreen();
  await fireEvent.press(
    screen.getByRole('button', {name: 'Quitar archivo adjunto'}),
  );
  expect(screen.queryByText(file.name)).toBeNull();
  expect(onChangeText).not.toHaveBeenCalled();
  await fireEvent.press(screen.getByRole('button', {name: 'Enviar mensaje'}));
  expect(onSubmit).toHaveBeenCalledTimes(1);
});

it('reemplaza la selección, muestra sus errores y tolera un fallo del selector', async () => {
  jest.useFakeTimers();
  picker
    .mockResolvedValueOnce({canceled: false, assets: [file]})
    .mockResolvedValueOnce({
      canceled: false,
      assets: [
        {
          ...file,
          name: 'directorio/otro.pdf',
          size: MAX_ATTACHMENT_SIZE_BYTES + 1,
        },
      ],
    })
    .mockRejectedValueOnce(new Error('selector no disponible'));
  await render(
    <MessageInput value="hola" onChangeText={jest.fn()} onSubmit={jest.fn()} />,
  );

  const clip = screen.getByRole('button', {name: 'Adjuntar archivo'});
  await fireEvent.press(clip);
  await finishValidation();
  expect(
    screen.getByText('El envío de archivos aún no está disponible.'),
  ).toBeOnTheScreen();
  expect(screen.getByText(file.name)).toBeOnTheScreen();
  await fireEvent.press(clip);
  expect(screen.queryByText(file.name)).toBeNull();
  await finishValidation();
  await waitFor(() => {
    expect(
      screen.getByText('El nombre del archivo no es válido.'),
    ).toBeOnTheScreen();
    expect(
      screen.getByText('El archivo debe pesar como máximo 30 MB.'),
    ).toBeOnTheScreen();
  });
  await fireEvent.press(clip);
  expect(
    await screen.findByText('No se pudo abrir el selector de archivos.'),
  ).toBeOnTheScreen();
  expect(screen.getByText('directorio/otro.pdf')).toBeOnTheScreen();
});

it('descarta un resultado tardío del selector al cambiar de conversación', async () => {
  let finish: (
    result: Awaited<ReturnType<typeof getDocumentAsync>>,
  ) => void = () => {};
  picker.mockReturnValueOnce(
    new Promise(resolve => {
      finish = resolve;
    }),
  );
  const props = {
    value: 'borrador',
    onChangeText: jest.fn(),
    onSubmit: jest.fn(),
  };
  const {rerender} = await render(<MessageInput key="origen" {...props} />);
  await fireEvent.press(screen.getByRole('button', {name: 'Adjuntar archivo'}));
  await rerender(<MessageInput key="destino" {...props} />);
  await act(async () => finish({canceled: false, assets: [file]}));
  expect(screen.queryByText(file.name)).toBeNull();
  expect(screen.getByRole('button', {name: 'Enviar mensaje'})).toBeEnabled();
});

it('permite quitar el archivo mientras espera la validación', async () => {
  jest.useFakeTimers();
  picker.mockResolvedValueOnce({canceled: false, assets: [file]});
  await render(
    <MessageInput
      value="borrador"
      onChangeText={jest.fn()}
      onSubmit={jest.fn()}
    />,
  );

  await fireEvent.press(screen.getByRole('button', {name: 'Adjuntar archivo'}));
  expect(screen.getByText('Validando archivo…')).toBeOnTheScreen();
  await fireEvent.press(
    screen.getByRole('button', {name: 'Quitar archivo adjunto'}),
  );
  await finishValidation();

  expect(screen.queryByText(file.name)).toBeNull();
  expect(screen.getByRole('button', {name: 'Enviar mensaje'})).toBeEnabled();
});

it('envía un archivo sin texto por el flujo de transferencia y lo quita al vincularlo', async () => {
  jest.useFakeTimers();
  picker.mockResolvedValueOnce({canceled: false, assets: [file]});
  const start = jest.fn();
  const sendText = jest.fn();
  await render(
    <MessageInput
      value=""
      onChangeText={jest.fn()}
      onSubmit={sendText}
      attachmentTransfer={{start}}
    />,
  );

  await fireEvent.press(screen.getByRole('button', {name: 'Adjuntar archivo'}));
  expect(screen.getByRole('button', {name: 'Enviar mensaje'})).toBeDisabled();
  await finishValidation();
  await fireEvent.press(screen.getByRole('button', {name: 'Enviar mensaje'}));
  expect(start).toHaveBeenCalledWith(file, expect.any(Function));
  expect(sendText).not.toHaveBeenCalled();
  expect(screen.getByText(file.name)).toBeOnTheScreen();

  await act(async () => start.mock.calls[0]![1]());
  expect(screen.queryByText(file.name)).toBeNull();
});
