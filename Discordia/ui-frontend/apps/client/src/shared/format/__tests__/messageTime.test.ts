import {formatMessageTime} from '../messageTime';

// Mediodía local: restar horas o días no cruza el límite del día por accidente.
const now = new Date(2026, 9, 9, 12, 0, 0);

describe('formatMessageTime', () => {
  it('usa "Hoy" para mensajes del mismo día', () => {
    const iso = new Date(now.getTime() - 60 * 60 * 1000).toISOString();

    expect(formatMessageTime(iso, now)).toMatch(/^Hoy a las \d{2}:\d{2}$/);
  });

  it('usa "Ayer" para el día anterior', () => {
    const iso = new Date(now.getTime() - 24 * 60 * 60 * 1000).toISOString();

    expect(formatMessageTime(iso, now)).toMatch(/^Ayer a las \d{2}:\d{2}$/);
  });

  it('usa fecha corta para mensajes más viejos', () => {
    const iso = new Date(now.getTime() - 5 * 24 * 60 * 60 * 1000).toISOString();

    expect(formatMessageTime(iso, now)).toMatch(/^\d{2}\/\d{2} \d{2}:\d{2}$/);
  });

  it('devuelve vacío si la fecha es inválida', () => {
    expect(formatMessageTime('no-es-fecha', now)).toBe('');
  });
});
