import {RecoverPasswordSchema} from '../model/RecoverPasswordModel';

describe('RecoverPasswordSchema', () => {
  it('acepta un formulario válido con token y contraseñas coincidentes', () => {
    expect(
      RecoverPasswordSchema.safeParse({
        token: 'mi-token',
        newPassword: 'Abcd1234',
        confirmNewPassword: 'Abcd1234',
      }).success,
    ).toBe(true);
  });

  it('rechaza tokens vacíos', () => {
    expect(
      RecoverPasswordSchema.safeParse({
        token: '',
        newPassword: 'Abcd1234',
        confirmNewPassword: 'Abcd1234',
      }).success,
    ).toBe(false);
  });

  it('rechaza contraseñas demasiado cortas', () => {
    expect(
      RecoverPasswordSchema.safeParse({
        token: 'mi-token',
        newPassword: 'abc',
        confirmNewPassword: 'abc',
      }).success,
    ).toBe(false);
  });

  it('rechaza si las contraseñas no coinciden', () => {
    expect(
      RecoverPasswordSchema.safeParse({
        token: 'mi-token',
        newPassword: 'Abcd1234',
        confirmNewPassword: 'Otra1234',
      }).success,
    ).toBe(false);
  });

  it('rechaza contraseñas que exceden el límite del contrato', () => {
    const password = `Abcd1234${'x'.repeat(57)}`;
    expect(
      RecoverPasswordSchema.safeParse({
        token: 'mi-token',
        newPassword: password,
        confirmNewPassword: password,
      }).success,
    ).toBe(false);
  });
});
