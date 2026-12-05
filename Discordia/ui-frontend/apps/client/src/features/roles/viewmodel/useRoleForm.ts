import {zodResolver} from '@hookform/resolvers/zod';
import {useForm} from 'react-hook-form';

import {EditRoleFormSchema, RoleFormSchema} from '../model/RoleForm';
import type {EditRoleForm, RoleForm} from '../model/RoleForm';
import type {Role} from '../model/RoleModel';
import type {CreateRoleInput, UpdateRoleInput} from '../model/RoleRepository';
import {DEFAULT_ROLE_COLOR} from '../model/RoleModel';

/** Convierte el formulario de alta a lo que espera `CreateRoleInput`. */
function toCreateInput(form: RoleForm): CreateRoleInput {
  return {name: form.name, color: form.color};
}

/**
 * Convierte el formulario de edición a `UpdateRoleInput` mandando solo lo que
 * cambió: el backend aplica únicamente los campos presentes, así que un campo
 * igual al actual no debe viajar.
 */
export function toUpdateInput(form: EditRoleForm, role: Role): UpdateRoleInput {
  const changed = (current: string, next: string) => current !== next;

  return {
    ...(changed(role.name, form.name) ? {name: form.name} : {}),
    ...(changed(role.color, form.color) ? {color: form.color} : {}),
    ...(changed(String(role.position), form.position)
      ? {position: Number(form.position)}
      : {}),
  };
}

/**
 * Formularios de alta y edición de un rol.
 *
 * `role` es el que se está editando, o `null` para dar de alta. El formulario de
 * edición arranca con los valores de ese rol, así que el modal que lo usa tiene
 * que remontarlo al cambiar de rol (`key` por `roleId`): los valores iniciales
 * de react-hook-form se leen una sola vez, al montar.
 */
export function useRoleForm({
  role,
  onCreate,
  onUpdate,
}: {
  role: Role | null;
  onCreate: (input: CreateRoleInput) => Promise<boolean>;
  onUpdate: (roleId: number, input: UpdateRoleInput) => Promise<boolean>;
}) {
  const create = useForm<RoleForm>({
    resolver: zodResolver(RoleFormSchema),
    defaultValues: {name: '', color: DEFAULT_ROLE_COLOR},
  });

  const edit = useForm<EditRoleForm>({
    resolver: zodResolver(EditRoleFormSchema),
    defaultValues: {
      name: role?.name ?? '',
      color: role?.color ?? '#5B6EF5',
      position: String(role?.position ?? 0),
    },
  });

  const submitCreate = create.handleSubmit(async form => {
    await onCreate(toCreateInput(form));
  });

  const submitEdit = edit.handleSubmit(async form => {
    if (role) {
      await onUpdate(role.roleId, toUpdateInput(form, role));
    }
  });

  return {
    create,
    edit,
    submitCreate,
    submitEdit,
    watchCreate: create.watch,
    watchEdit: edit.watch,
  };
}
