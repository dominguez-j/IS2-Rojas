import {act, renderHook, waitFor} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {useCreateCategoryForm} from '../viewmodel/useCreateCategoryForm';

describe('useCreateCategoryForm', () => {
  it('envía el nombre recortado y notifica éxito', async () => {
    let resolveRequest!: () => void;
    const repository = {
      createCategory: jest.fn(
        () =>
          new Promise<void>(resolve => {
            resolveRequest = resolve;
          }),
      ),
    };
    const onCreated = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateCategoryForm({
        serverId: 'server-1',
        repository,
        onCreated,
      });
      const {field} = useController({control: form.control, name: 'name'});
      return {form, field};
    });

    await act(async () => {
      result.current.field.onChange('  comunidad  ');
    });

    let submission!: Promise<void>;
    await act(async () => {
      submission = result.current.form.handleSubmit(
        result.current.form.onSubmit,
      )();
    });

    await waitFor(() =>
      expect(repository.createCategory).toHaveBeenCalledTimes(1),
    );
    expect(repository.createCategory).toHaveBeenCalledWith(
      'server-1',
      'comunidad',
    );
    expect(onCreated).not.toHaveBeenCalled();

    await act(async () => {
      resolveRequest();
      await submission;
    });
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('muestra un error claro cuando el endpoint falla', async () => {
    const repository = {
      createCategory: jest
        .fn()
        .mockRejectedValue(new Error('Backend unavailable')),
    };
    const setSubmitError = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateCategoryForm({
        serverId: 'server-1',
        repository,
        setSubmitError,
      });
      const {field} = useController({control: form.control, name: 'name'});
      return {form, field};
    });

    await act(async () => {
      result.current.field.onChange('comunidad');
    });
    await act(async () => {
      await result.current.form.handleSubmit(result.current.form.onSubmit)();
    });

    expect(setSubmitError).toHaveBeenCalledWith(
      'No se pudo crear la categoría. Intentá nuevamente.',
    );
  });
});
