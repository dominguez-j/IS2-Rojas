import {EMAIL_MAX_LENGTH} from '@discordia/contracts';

import {ForgotPasswordSchema} from '../model/ForgotPasswordModel';

const validForm = {
  email: 'usuario@ejemplo.com',
};

describe('ForgotPasswordSchema', () => {
  it('acepta un email válido', () => {
    expect(ForgotPasswordSchema.safeParse(validForm).success).toBe(true);
  });

  it('rechaza emails vacíos', () => {
    expect(ForgotPasswordSchema.safeParse({email: ''}).success).toBe(false);
  });

  it('rechaza emails sin formato válido', () => {
    expect(ForgotPasswordSchema.safeParse({email: 'notanemail'}).success).toBe(
      false,
    );
    expect(
      ForgotPasswordSchema.safeParse({email: '<script>@example.com'}).success,
    ).toBe(false);
  });

  it('rechaza emails que exceden el límite del contrato', () => {
    expect(
      ForgotPasswordSchema.safeParse({
        email: `${'a'.repeat(EMAIL_MAX_LENGTH)}@e.com`,
      }).success,
    ).toBe(false);
  });
});
