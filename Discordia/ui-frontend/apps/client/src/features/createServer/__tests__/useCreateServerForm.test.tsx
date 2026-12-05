import {act, renderHook, waitFor} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {useCreateServerForm} from '../viewmodel/useCreateServerForm';

describe('useCreateServerForm', () => {
  it('mantiene isSubmitting y espera la respuesta antes de notificar éxito', async () => {
    let resolveRequest!: (serverId: string) => void;
    const repository = {
      createServer: jest.fn(
        () =>
          new Promise<string>(resolve => {
            resolveRequest = resolve;
          }),
      ),
    };
    const onCreated = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateServerForm({repository, onCreated});
      const {field} = useController({control: form.control, name: 'name'});
      return {form, field};
    });
    await act(async () => {
      result.current.field.onChange('Devs');
    });
    let submission!: Promise<void>;
    await act(async () => {
      submission = result.current.form.handleSubmit(
        result.current.form.onSubmit,
      )();
    });
    await waitFor(() =>
      expect(repository.createServer).toHaveBeenCalledTimes(1),
    );
    expect(result.current.form.isSubmitting).toBe(true);
    expect(onCreated).not.toHaveBeenCalled();
    await act(async () => {
      resolveRequest('server-1');
      await submission;
    });
    expect(result.current.form.isSubmitting).toBe(false);
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  const icon = {
    image: {
      uri: 'blob:icono',
      fileName: 'icono.png',
      mimeType: 'image/png' as const,
      blob: new Blob(['png']),
      width: 512,
      height: 512,
    },
    crop: {width: 512, height: 512, centerX: 5000, centerY: 5000, radius: 8000},
  };

  async function renderForm(
    createServer: jest.Mock,
    uploadIcon: jest.Mock,
    onCreated = jest.fn(),
    setSubmitError = jest.fn(),
  ) {
    const {result} = await renderHook(() => {
      const form = useCreateServerForm({
        repository: {createServer},
        uploadIcon,
        onCreated,
        setSubmitError,
      });
      const {field} = useController({control: form.control, name: 'name'});
      return {form, field};
    });
    await act(async () => {
      result.current.field.onChange('Devs');
    });
    const submit = () =>
      act(async () => {
        await result.current.form.handleSubmit(result.current.form.onSubmit)();
      });
    return {result, submit};
  }

  it('sube el ícono elegido al servidor recién creado, antes de volver a la lista', async () => {
    const order: string[] = [];
    const createServer = jest.fn().mockResolvedValue('server-1');
    const uploadIcon = jest.fn(async () => {
      order.push('upload');
    });
    const onCreated = jest.fn(() => order.push('created'));
    const {result, submit} = await renderForm(
      createServer,
      uploadIcon,
      onCreated,
    );
    await act(async () => {
      result.current.form.setIcon(icon);
    });
    await submit();

    expect(uploadIcon).toHaveBeenCalledWith(
      'server-1',
      {
        mimeType: 'image/png',
        blob: icon.image.blob,
        crop: icon.crop,
      },
      icon.image.uri,
    );
    expect(order).toEqual(['upload', 'created']);
  });

  it('crea el servidor sin ícono si no se eligió una imagen', async () => {
    const createServer = jest.fn().mockResolvedValue('server-1');
    const uploadIcon = jest.fn();
    const onCreated = jest.fn();
    const {submit} = await renderForm(createServer, uploadIcon, onCreated);
    await submit();

    expect(onCreated).toHaveBeenCalledTimes(1);
    expect(uploadIcon).not.toHaveBeenCalled();
  });

  it('quitar la imagen elegida deja el servidor sin ícono', async () => {
    const createServer = jest.fn().mockResolvedValue('server-1');
    const uploadIcon = jest.fn();
    const {result, submit} = await renderForm(createServer, uploadIcon);
    await act(async () => {
      result.current.form.setIcon(icon);
    });
    await act(async () => {
      result.current.form.setIcon(null);
    });
    await submit();

    expect(createServer).toHaveBeenCalledTimes(1);
    expect(uploadIcon).not.toHaveBeenCalled();
  });

  it('no sube el ícono si la creación falla', async () => {
    const createServer = jest.fn().mockRejectedValue(new Error('500'));
    const uploadIcon = jest.fn();
    const onCreated = jest.fn();
    const setSubmitError = jest.fn();
    const {result, submit} = await renderForm(
      createServer,
      uploadIcon,
      onCreated,
      setSubmitError,
    );
    await act(async () => {
      result.current.form.setIcon(icon);
    });
    await submit();

    expect(setSubmitError).toHaveBeenLastCalledWith(
      'No se pudo crear el servidor. Intentá nuevamente.',
    );
    expect(onCreated).not.toHaveBeenCalled();
    expect(uploadIcon).not.toHaveBeenCalled();
  });
});
