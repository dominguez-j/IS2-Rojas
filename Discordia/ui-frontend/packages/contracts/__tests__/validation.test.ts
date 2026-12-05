import {
  getEmailIssue,
  getMissingPasswordRequirements,
  isValidEmail,
  validateUsername,
} from '../src/validation';

describe('isValidEmail', () => {
  it('acepta un email con formato válido', () => {
    expect(isValidEmail('vos@ejemplo.com')).toBe(true);
  });

  it('rechaza un email con formato inválido', () => {
    expect(isValidEmail('vos-arroba-ejemplo.com')).toBe(false);
    expect(isValidEmail('user<script>@ejemplo.com')).toBe(false);
  });
});

describe('getEmailIssue', () => {
  it('distingue el email vacío del que no tiene @', () => {
    expect(getEmailIssue('   ')).toBe('required');
    expect(getEmailIssue('vos.ejemplo.com')).toBe('missing-at');
  });

  it('detecta dominio sin punto y espacios', () => {
    expect(getEmailIssue('vos@ejemplo')).toBe('missing-domain-dot');
    expect(getEmailIssue('vos @ejemplo.com')).toBe('has-spaces');
  });

  it('corta en el límite de caracteres del contrato', () => {
    expect(isValidEmail(`${'a'.repeat(35)}@b.co`)).toBe(true);
    expect(getEmailIssue(`${'a'.repeat(36)}@b.co`)).toBe('too-long');
  });
});

describe('getMissingPasswordRequirements', () => {
  it('nombra cada requisito incumplido', () => {
    expect(getMissingPasswordRequirements('abc')).toEqual([
      'length',
      'uppercase',
      'number',
    ]);
    expect(getMissingPasswordRequirements('Abcd1234')).toEqual([]);
  });
});

describe('validateUsername', () => {
  it('acepta un nombre de usuario válido', () => {
    const result = validateUsername('nova_user');
    expect(result.valid).toBe(true);
    expect(result.normalized).toBe('nova_user');
  });

  it('acepta nombre de usuario con punto', () => {
    const result = validateUsername('nova.user');
    expect(result.valid).toBe(true);
    expect(result.normalized).toBe('nova.user');
  });

  it('acepta nombre de usuario con números', () => {
    const result = validateUsername('user123');
    expect(result.valid).toBe(true);
    expect(result.normalized).toBe('user123');
  });

  it('normaliza a minúsculas', () => {
    const result = validateUsername('Nova_User');
    expect(result.valid).toBe(true);
    expect(result.normalized).toBe('nova_user');
  });

  it('rechaza nombre de usuario vacío', () => {
    const result = validateUsername('');
    expect(result.valid).toBe(false);
    expect(result.error).toBe('El nombre de usuario es obligatorio.');
  });

  it('rechaza nombre de usuario muy corto', () => {
    const result = validateUsername('a');
    expect(result.valid).toBe(false);
    expect(result.error).toContain('al menos 2 caracteres');
  });

  it('rechaza nombre de usuario muy largo', () => {
    const result = validateUsername('a'.repeat(23));
    expect(result.valid).toBe(false);
    expect(result.error).toContain('superar los 22 caracteres');
  });

  it('rechaza nombre de usuario que no empieza con letra o número', () => {
    const result = validateUsername('_user');
    expect(result.valid).toBe(false);
    expect(result.error).toBe(
      'El nombre de usuario debe comenzar con una letra o un número.',
    );
  });

  it('rechaza nombre de usuario con caracteres no permitidos', () => {
    const result = validateUsername('user-name');
    expect(result.valid).toBe(false);
    expect(result.error).toContain('solo puede contener');
  });

  it('rechaza nombre de usuario con puntos consecutivos', () => {
    const result = validateUsername('user..name');
    expect(result.valid).toBe(false);
    expect(result.error).toContain('..');
  });

  it('rechaza nombre de usuario con @', () => {
    const result = validateUsername('user@name');
    expect(result.valid).toBe(false);
    expect(result.error).toContain('@');
  });

  it('rechaza nombre de usuario con #', () => {
    const result = validateUsername('user#name');
    expect(result.valid).toBe(false);
    expect(result.error).toContain('#');
  });

  it('rechaza nombre de usuario con :', () => {
    const result = validateUsername('user:name');
    expect(result.valid).toBe(false);
    expect(result.error).toContain(':');
  });

  it('rechaza nombre de usuario con backtick', () => {
    const result = validateUsername('user`name');
    expect(result.valid).toBe(false);
    expect(result.error).toContain('`');
  });

  it('rechaza palabras reservadas', () => {
    const result = validateUsername('everyone');
    expect(result.valid).toBe(false);
    expect(result.error).toBe('Este nombre de usuario no está disponible.');
  });

  it('rechaza palabras reservadas con mayúsculas', () => {
    const result = validateUsername('EVERYONE');
    expect(result.valid).toBe(false);
    expect(result.error).toBe('Este nombre de usuario no está disponible.');
  });

  it('rechaza palabras reservadas mixtas', () => {
    const result = validateUsername('EvErYoNe');
    expect(result.valid).toBe(false);
    expect(result.error).toBe('Este nombre de usuario no está disponible.');
  });
});
