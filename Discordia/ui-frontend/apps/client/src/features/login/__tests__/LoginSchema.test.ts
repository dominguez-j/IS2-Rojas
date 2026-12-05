import {EMAIL_MAX_LENGTH} from '@discordia/contracts';

import {LoginSchema} from '../model/LoginModel';

const validCredentials = {
  identifier: 'vos@ejemplo.com',
  password: 'Abcd1234',
};

describe('LoginSchema', () => {
  it('acepta credenciales válidas', () => {
    expect(LoginSchema.safeParse(validCredentials).success).toBe(true);
    expect(
      LoginSchema.safeParse({...validCredentials, identifier: 'nova_user'})
        .success,
    ).toBe(true);
  });

  it('rechaza credenciales vacías', () => {
    expect(LoginSchema.safeParse({identifier: '', password: ''}).success).toBe(
      false,
    );
  });

  it('rechaza identificadores que no son email ni username válido', () => {
    expect(
      LoginSchema.safeParse({
        ...validCredentials,
        identifier: 'nombre con espacios',
      }).success,
    ).toBe(false);
    expect(
      LoginSchema.safeParse({
        ...validCredentials,
        identifier: 'user<script>@e.com',
      }).success,
    ).toBe(false);
  });

  it('rechaza emails que exceden el límite del contrato', () => {
    expect(
      LoginSchema.safeParse({
        ...validCredentials,
        identifier: `${'a'.repeat(EMAIL_MAX_LENGTH)}@e.com`,
      }).success,
    ).toBe(false);
  });

  it('rechaza contraseñas que exceden el límite del contrato', () => {
    expect(
      LoginSchema.safeParse({
        ...validCredentials,
        password: `Abcd1234${'x'.repeat(57)}`,
      }).success,
    ).toBe(false);
  });
});
