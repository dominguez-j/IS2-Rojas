import {
  buildMentionCandidates,
  filterMentionCandidates,
  findMentionQuery,
  insertMention,
} from '../model/MentionCandidates';
import type {ServerMember} from '../model/ServerModel';

function member(username: string, name: string): ServerMember {
  return {
    id: username,
    username,
    name,
    initials: name.slice(0, 1),
    color: '#000000',
    state: 'online',
    roles: [],
  };
}

describe('MentionCandidates', () => {
  it('arma usuarios, roles y @everyone sin repetir', () => {
    const candidates = buildMentionCandidates(
      [
        member('lucia', 'Lucía'),
        member('mateo', 'Mateo'),
        member('lucia', 'Lucía'),
      ],
      ['Moderador', 'Moderador', '@everyone'],
      true,
    );

    expect(
      candidates.map(candidate => `${candidate.kind}:${candidate.value}`),
    ).toEqual([
      'everyone:everyone',
      'user:lucia',
      'user:mateo',
      'role:Moderador',
    ]);
  });

  it('omite @everyone cuando el usuario no tiene el permiso', () => {
    const candidates = buildMentionCandidates(
      [member('lucia', 'Lucía')],
      [],
      false,
    );

    expect(candidates.some(candidate => candidate.kind === 'everyone')).toBe(
      false,
    );
  });

  it('detecta el token que se está escribiendo antes del cursor', () => {
    expect(findMentionQuery('hola @ma', 8)).toEqual({start: 5, query: 'ma'});
    expect(findMentionQuery('hola @ma y algo', 8)).toEqual({
      start: 5,
      query: 'ma',
    });
  });

  it('ignora emails, tokens terminados y textos sin arroba', () => {
    expect(findMentionQuery('foo@bar', 7)).toBeNull();
    expect(findMentionQuery('hola @mateo ', 12)).toBeNull();
    expect(findMentionQuery('hola', 4)).toBeNull();
  });

  it('filtra por username o alias y limita las sugerencias', () => {
    const candidates = buildMentionCandidates(
      [member('lucia', 'Lucía'), member('mateo', 'Mateo')],
      ['Moderador'],
      true,
    );

    expect(filterMentionCandidates(candidates, 'lu').map(c => c.value)).toEqual(
      ['lucia'],
    );
    expect(
      filterMentionCandidates(candidates, 'Mat').map(c => c.value),
    ).toEqual(['mateo']);
    expect(
      filterMentionCandidates(candidates, 'mode').map(c => c.value),
    ).toEqual(['Moderador']);
  });

  it('inserta el token reemplazando la consulta y deja un espacio', () => {
    expect(
      insertMention('hola @ma', 5, 8, {
        kind: 'user',
        value: 'mateo',
        label: 'Mateo',
      }),
    ).toEqual({text: 'hola @mateo ', cursor: 12});
  });
});
