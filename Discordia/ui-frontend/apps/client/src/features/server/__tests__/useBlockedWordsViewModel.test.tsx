import {act, renderHook} from '@testing-library/react-native';

import type {ServerRepository} from '../model/ServerRepository';
import {
  normalizeBlockedWord,
  useBlockedWordsViewModel,
} from '../viewmodel/useBlockedWordsViewModel';

describe('normalizeBlockedWord', () => {
  it('pasa a minúsculas y recorta los bordes', () => {
    expect(normalizeBlockedWord('  Insulto ')).toBe('insulto');
  });

  it('rechaza una palabra vacía', () => {
    expect(normalizeBlockedWord('   ')).toBeNull();
  });

  it('rechaza palabras con espacios o símbolos', () => {
    expect(normalizeBlockedWord('mala palabra')).toBeNull();
    expect(normalizeBlockedWord('spam1')).toBeNull();
    expect(normalizeBlockedWord('no-se')).toBeNull();
  });

  it('acepta letras con acentos', () => {
    expect(normalizeBlockedWord('Ñoño')).toBe('ñoño');
  });
});

describe('useBlockedWordsViewModel', () => {
  function repository(initial: string[]): ServerRepository {
    return {
      getBlockedWords: jest.fn().mockResolvedValue(initial),
      updateBlockedWords: jest
        .fn()
        .mockImplementation((_id, words) => Promise.resolve(words)),
    } as unknown as ServerRepository;
  }

  /** Renderiza el hook y dispara la carga inicial, como hace la pantalla al montar. */
  async function renderLoaded(initial: string[]) {
    const view = await renderHook(() =>
      useBlockedWordsViewModel({
        serverId: 'dv',
        repository: repository(initial),
      }),
    );
    await act(async () => {
      await view.result.current.reload();
    });
    return view;
  }

  it('carga las palabras iniciales', async () => {
    const {result} = await renderLoaded(['insulto']);

    expect(result.current.words).toEqual(['insulto']);
    expect(result.current.isLoading).toBe(false);
  });

  it('agrega una palabra normalizada y marca la lista como sucia', async () => {
    const {result} = await renderLoaded([]);

    await act(async () => {
      expect(result.current.addWord('Spam')).toBeNull();
    });

    expect(result.current.words).toEqual(['spam']);
    expect(result.current.dirty).toBe(true);
  });

  it('rechaza una palabra inválida o duplicada sin modificar la lista', async () => {
    const {result} = await renderLoaded(['spam']);

    await act(async () => {
      expect(result.current.addWord('mala palabra')).not.toBeNull();
      expect(result.current.addWord('spam')).not.toBeNull();
    });

    expect(result.current.words).toEqual(['spam']);
  });

  it('quita una palabra y marca la lista como sucia', async () => {
    const {result} = await renderLoaded(['insulto', 'spam']);

    await act(async () => {
      result.current.removeWord('insulto');
    });

    expect(result.current.words).toEqual(['spam']);
    expect(result.current.dirty).toBe(true);
  });

  it('guarda la lista completa y deja de estar sucia', async () => {
    const repo = repository([]);
    const view = await renderHook(() =>
      useBlockedWordsViewModel({serverId: 'dv', repository: repo}),
    );
    await act(async () => {
      await view.result.current.reload();
      view.result.current.addWord('spam');
    });
    await act(async () => {
      await view.result.current.save();
    });

    expect(repo.updateBlockedWords).toHaveBeenCalledWith('dv', ['spam']);
    expect(view.result.current.dirty).toBe(false);
  });
});
