import {act, renderHook, waitFor} from '@testing-library/react-native';
import {useController} from 'react-hook-form';

import {useCreateChannelForm} from '../viewmodel/useCreateChannelForm';

describe('useCreateChannelForm', () => {
  it('envía el nombre recortado con tipo TEXT y notifica éxito', async () => {
    const repository = {createChannel: jest.fn()};
    const onCreated = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateChannelForm({
        serverId: 'server-1',
        repository,
        onCreated,
      });
      const {field: nameField} = useController({
        control: form.control,
        name: 'name',
      });
      const {field: typeField} = useController({
        control: form.control,
        name: 'type',
      });
      return {form, nameField, typeField};
    });

    await act(async () => {
      result.current.nameField.onChange('  general  ');
      result.current.typeField.onChange('TEXT');
    });

    await act(async () => {
      await result.current.form.handleSubmit(result.current.form.onSubmit)();
    });

    await waitFor(() =>
      expect(repository.createChannel).toHaveBeenCalledTimes(1),
    );
    expect(repository.createChannel).toHaveBeenCalledWith(
      'server-1',
      'general',
      'TEXT',
      undefined,
      undefined,
    );
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('envía el tipo VOICE cuando se selecciona', async () => {
    const repository = {createChannel: jest.fn()};
    const onCreated = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateChannelForm({
        serverId: 'server-1',
        repository,
        onCreated,
      });
      const {field: nameField} = useController({
        control: form.control,
        name: 'name',
      });
      const {field: typeField} = useController({
        control: form.control,
        name: 'type',
      });
      return {form, nameField, typeField};
    });

    await act(async () => {
      result.current.nameField.onChange('voice-channel');
      result.current.typeField.onChange('VOICE');
    });

    await act(async () => {
      await result.current.form.handleSubmit(result.current.form.onSubmit)();
    });

    await waitFor(() =>
      expect(repository.createChannel).toHaveBeenCalledTimes(1),
    );
    expect(repository.createChannel).toHaveBeenCalledWith(
      'server-1',
      'voice-channel',
      'VOICE',
      undefined,
      undefined,
    );
  });

  it('usa initialType como valor por defecto', async () => {
    const repository = {createChannel: jest.fn()};
    const onCreated = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateChannelForm({
        serverId: 'server-1',
        repository,
        onCreated,
        initialType: 'VOICE',
      });
      const {field} = useController({control: form.control, name: 'type'});
      return {form, field};
    });

    expect(result.current.field.value).toBe('VOICE');
  });

  it('envía categoryId cuando se proporciona', async () => {
    const repository = {createChannel: jest.fn()};
    const onCreated = jest.fn();
    const {result} = await renderHook(() => {
      const form = useCreateChannelForm({
        serverId: 'server-1',
        repository,
        onCreated,
        categoryId: 'cat-1',
      });
      const {field: nameField} = useController({
        control: form.control,
        name: 'name',
      });
      const {field: typeField} = useController({
        control: form.control,
        name: 'type',
      });
      return {form, nameField, typeField};
    });

    await act(async () => {
      result.current.nameField.onChange('general');
      result.current.typeField.onChange('TEXT');
    });

    await act(async () => {
      await result.current.form.handleSubmit(result.current.form.onSubmit)();
    });

    await waitFor(() =>
      expect(repository.createChannel).toHaveBeenCalledTimes(1),
    );
    expect(repository.createChannel).toHaveBeenCalledWith(
      'server-1',
      'general',
      'TEXT',
      'cat-1',
      undefined,
    );
  });
});
