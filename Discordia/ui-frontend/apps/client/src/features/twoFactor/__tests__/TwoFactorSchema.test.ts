import {
  TwoFactorConfirmSchema,
  TwoFactorLoginSchema,
  TwoFactorPasswordSchema,
} from '../model/TwoFactorModel';

describe('esquemas de 2FA', () => {
  it('el login acepta 6 dígitos en modo app', () => {
    expect(
      TwoFactorLoginSchema.safeParse({useRecoveryCode: false, code: ' 123456 '})
        .success,
    ).toBe(true);
    expect(
      TwoFactorLoginSchema.safeParse({
        useRecoveryCode: false,
        code: 'k7mq-2xpd',
      }).success,
    ).toBe(false);
  });

  it('el login acepta códigos de recuperación con o sin guion', () => {
    for (const code of ['k7mq-2xpd', 'K7MQ2XPD']) {
      expect(
        TwoFactorLoginSchema.safeParse({useRecoveryCode: true, code}).success,
      ).toBe(true);
    }
    const result = TwoFactorLoginSchema.safeParse({
      useRecoveryCode: true,
      code: '123456',
    });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toContain('xxxx-xxxx');
  });

  it('la confirmación pide exactamente 6 dígitos', () => {
    expect(TwoFactorConfirmSchema.safeParse({code: '123456'}).success).toBe(
      true,
    );
    expect(TwoFactorConfirmSchema.safeParse({code: '12345'}).success).toBe(
      false,
    );
    expect(TwoFactorConfirmSchema.safeParse({code: '12345a'}).success).toBe(
      false,
    );
  });

  it('desactivar pide la contraseña', () => {
    expect(TwoFactorPasswordSchema.safeParse({password: ''}).success).toBe(
      false,
    );
    expect(
      TwoFactorPasswordSchema.safeParse({password: 'Abcd1234'}).success,
    ).toBe(true);
  });
});
