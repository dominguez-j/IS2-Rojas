import {
  formatMentionCount,
  isMentionForCurrentUser,
  mentionCountLabel,
  withSelfMentions,
} from '../model/MessageMentions';
import type {MessageMention} from '../model/ServerModel';

describe('MessageMentions', () => {
  it('reconoce una mención directa al username sin distinguir mayúsculas', () => {
    expect(
      isMentionForCurrentUser({kind: 'user', target: 'Lucia'}, 'lucia', []),
    ).toBe(true);
  });

  it('reconoce un rol propio sin distinguir mayúsculas', () => {
    expect(
      isMentionForCurrentUser({kind: 'role', target: 'Moderador'}, 'lucia', [
        'moderador',
        'Staff',
      ]),
    ).toBe(true);
  });

  it('no considera propio un rol que el usuario no tiene', () => {
    expect(
      isMentionForCurrentUser({kind: 'role', target: 'Staff'}, 'lucia', [
        'Moderador',
      ]),
    ).toBe(false);
  });

  it('considera propio @everyone', () => {
    expect(
      isMentionForCurrentUser(
        {kind: 'everyone', target: 'everyone'},
        'lucia',
        [],
      ),
    ).toBe(true);
  });

  it('formatea el contador para los badges', () => {
    expect(formatMentionCount(1)).toBe('1');
    expect(formatMentionCount(99)).toBe('99');
    expect(formatMentionCount(100)).toBe('99+');
  });

  it('usa singular y plural en la etiqueta accesible', () => {
    expect(mentionCountLabel(1)).toBe('1 mención');
    expect(mentionCountLabel(2)).toBe('2 menciones');
  });

  it('marca self en las menciones que le corresponden', () => {
    const mentions: MessageMention[] = [
      {kind: 'user', target: 'mateo'},
      {kind: 'role', target: 'Moderador'},
      {kind: 'everyone', target: 'everyone'},
    ];

    expect(
      withSelfMentions(mentions, 'lucia', ['Moderador']).map(m => m.self),
    ).toEqual([false, true, true]);
  });
});
