import {PinLoginSchema, PinSetupSchema} from '../model/DevicePinModel';

describe('esquemas del PIN', () => {
  it.each(['123456', '123456789012'])('acepta %s', pin => {
    expect(PinLoginSchema.safeParse({pin}).success).toBe(true);
  });

  it.each(['', '12345', '1234567890123', '12a456'])('rechaza %p', pin => {
    expect(PinLoginSchema.safeParse({pin}).success).toBe(false);
  });

  it('exige que la confirmación coincida', () => {
    const result = PinSetupSchema.safeParse({
      pin: '482915',
      confirmPin: '482916',
      password: 'Password123',
      twoFactorCode: '',
    });

    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.path).toEqual(['confirmPin']);
  });

  it('exige la contraseña actual', () => {
    const result = PinSetupSchema.safeParse({
      pin: '482915',
      confirmPin: '482915',
      password: '',
      twoFactorCode: '',
    });

    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.path).toEqual(['password']);
  });
});
