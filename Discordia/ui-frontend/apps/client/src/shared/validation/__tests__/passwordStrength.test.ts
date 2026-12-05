import {getPasswordStrength} from '../passwordStrength';

describe('getPasswordStrength', () => {
  it('clasifica el indicador visual de la contraseña', () => {
    expect(getPasswordStrength('')).toBe('empty');
    expect(getPasswordStrength('abc')).toBe('weak');
    expect(getPasswordStrength('Abcdefgh')).toBe('medium');
    expect(getPasswordStrength('Abcd1234')).toBe('acceptable');
    expect(getPasswordStrength('Abcd1234!extra')).toBe('strong');
  });
});
