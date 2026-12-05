import {renderHook} from '@testing-library/react-native';

import type {Role} from '../model/RoleModel';
import {toUpdateInput, useRoleForm} from '../viewmodel/useRoleForm';

const role: Role = {
  roleId: 7,
  name: 'Moderador',
  color: '#5B6EF5',
  position: 2,
  permissions: ['view_channels'],
};

const noop = async () => true;

describe('toUpdateInput', () => {
  it('manda solo el nombre cuando es lo único que cambió', () => {
    expect(
      toUpdateInput(
        {name: 'Moderación', color: '#5B6EF5', position: '2'},
        role,
      ),
    ).toEqual({name: 'Moderación'});
  });

  it('convierte la posición a número', () => {
    expect(
      toUpdateInput({name: 'Moderador', color: '#5B6EF5', position: '5'}, role),
    ).toEqual({position: 5});
  });

  it('no manda nada cuando el formulario no cambió', () => {
    expect(
      toUpdateInput({name: 'Moderador', color: '#5B6EF5', position: '2'}, role),
    ).toEqual({});
  });

  it('manda los tres campos cuando cambian todos', () => {
    expect(
      toUpdateInput({name: 'Admin', color: '#F59E0B', position: '0'}, role),
    ).toEqual({name: 'Admin', color: '#F59E0B', position: 0});
  });
});

describe('useRoleForm', () => {
  it('arranca el formulario de edición con los valores del rol', async () => {
    const {result} = await renderHook(() =>
      useRoleForm({
        role,
        onCreate: noop,
        onUpdate: noop,
      }),
    );

    expect(result.current.edit.getValues()).toEqual({
      name: 'Moderador',
      color: '#5B6EF5',
      position: '2',
    });
  });

  it('deja el formulario de alta vacío con un color por defecto', async () => {
    const {result} = await renderHook(() =>
      useRoleForm({
        role: null,
        onCreate: noop,
        onUpdate: noop,
      }),
    );

    expect(result.current.create.getValues()).toEqual({
      name: '',
      color: '#5B6EF5',
    });
  });

  it('envía el alta con el nombre recortado y el color escrito', async () => {
    const onCreate = jest.fn().mockResolvedValue(true);
    const {result} = await renderHook(() =>
      useRoleForm({
        role: null,
        onCreate,
        onUpdate: noop,
      }),
    );

    result.current.create.setValue('name', '  Moderador  ');
    result.current.create.setValue('color', '#5B6EF5');
    await result.current.submitCreate();

    expect(onCreate).toHaveBeenCalledWith({
      name: 'Moderador',
      color: '#5B6EF5',
    });
  });

  it('no envía el alta si el color no es hexadecimal', async () => {
    const onCreate = jest.fn().mockResolvedValue(true);
    const {result} = await renderHook(() =>
      useRoleForm({
        role: null,
        onCreate,
        onUpdate: noop,
      }),
    );

    result.current.create.setValue('name', 'Moderador');
    result.current.create.setValue('color', 'azul');
    await result.current.submitCreate();

    expect(onCreate).not.toHaveBeenCalled();
  });

  it('envía la edición solo con el campo que cambió', async () => {
    const onUpdate = jest.fn().mockResolvedValue(true);
    const {result} = await renderHook(() =>
      useRoleForm({
        role,
        onCreate: noop,
        onUpdate,
      }),
    );

    result.current.edit.setValue('name', 'Moderación');
    await result.current.submitEdit();

    expect(onUpdate).toHaveBeenCalledWith(7, {name: 'Moderación'});
  });

  it('rechaza una posición negativa', async () => {
    const onUpdate = jest.fn().mockResolvedValue(true);
    const {result} = await renderHook(() =>
      useRoleForm({
        role,
        onCreate: noop,
        onUpdate,
      }),
    );

    result.current.edit.setValue('position', '-1');
    await result.current.submitEdit();

    expect(onUpdate).not.toHaveBeenCalled();
  });
});
