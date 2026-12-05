import {EMAIL_MAX_LENGTH, USERNAME_MAX_LENGTH} from '@discordia/contracts';

import {RegisterFormSchema} from '../model/RegisterModel';

const validForm = {
  username: 'nova_user',
  email: 'vos@ejemplo.com',
  password: 'Abcd1234',
  confirmPassword: 'Abcd1234',
};

describe('RegisterFormSchema', () => {
  it('acepta un registro válido', () => {
    expect(RegisterFormSchema.safeParse(validForm).success).toBe(true);
  });

  it('rechaza contraseñas que exceden el límite del contrato', () => {
    const password = `Abcd1234${'x'.repeat(57)}`;
    expect(
      RegisterFormSchema.safeParse({
        ...validForm,
        password,
        confirmPassword: password,
      }).success,
    ).toBe(false);
  });

  it('rechaza confirmaciones de contraseña que exceden el límite', () => {
    const result = RegisterFormSchema.safeParse({
      ...validForm,
      confirmPassword: `Abcd1234${'x'.repeat(57)}`,
    });

    expect(result.success).toBe(false);
    // El tope corta antes del refine de "las contraseñas no coinciden".
    expect(result.error?.issues[0]?.message).toContain(
      'no puede superar los 64 caracteres',
    );
  });

  it('rechaza un email que excede el límite del contrato', () => {
    expect(
      RegisterFormSchema.safeParse({
        ...validForm,
        email: `${'a'.repeat(EMAIL_MAX_LENGTH)}@e.com`,
      }).success,
    ).toBe(false);
  });

  it('respeta el límite de caracteres del nombre de usuario', () => {
    const atLimit = 'a'.repeat(USERNAME_MAX_LENGTH);
    expect(
      RegisterFormSchema.safeParse({...validForm, username: atLimit}).success,
    ).toBe(true);
    expect(
      RegisterFormSchema.safeParse({...validForm, username: `${atLimit}a`})
        .success,
    ).toBe(false);
  });

  it.each([
    {username: '<script>alert(1)</script>'},
    {username: "admin' OR '1'='1"},
    {email: 'user<script>@ejemplo.com'},
    {password: 'abcdefgh'},
    {confirmPassword: 'Otra1234'},
  ])('rechaza un registro inválido: %j', change => {
    expect(
      RegisterFormSchema.safeParse({...validForm, ...change}).success,
    ).toBe(false);
  });
});
