import {colors} from '@discordia/design-system';

import {getStateColor, getStateLabel, presentedState} from '../memberState';

describe('memberState', () => {
  it('usa la presencia cuando se conoce y el estado del perfil mientras tanto', () => {
    expect(presentedState('online', 'offline')).toBe('offline');
    expect(presentedState('online', 'idle')).toBe('idle');
    expect(presentedState('do-not-disturb', undefined)).toBe('do-not-disturb');
  });

  it('a los demás muestra Invisible como desconectado', () => {
    expect(presentedState('hidden', undefined)).toBe('offline');
    expect(presentedState(undefined, undefined)).toBe('offline');
  });

  it('nombra y pinta el estado desconectado', () => {
    expect(getStateLabel('offline')).toBe('Desconectado');
    expect(getStateColor('offline')).toBe(colors.pending);
    expect(getStateLabel('hidden')).toBe('Invisible');
  });
});
