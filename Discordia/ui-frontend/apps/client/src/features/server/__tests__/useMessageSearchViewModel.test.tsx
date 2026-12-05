import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {MessageSearchResult} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {
  MESSAGE_SEARCH_PAGE_SIZE,
  useMessageSearchViewModel,
} from '../viewmodel/useMessageSearchViewModel';

const result: MessageSearchResult = {
  id: 'm1',
  channelId: 'general',
  authorId: 'mateo',
  authorName: 'mateo',
  authorInitials: 'MA',
  authorColor: '#3B82F6',
  text: 'hola mundo',
  time: 'Hoy a las 10:00',
};

function buildRepository(total = 1) {
  const searchMessages = jest.fn().mockResolvedValue({
    items: [result],
    total,
  });
  const repository = {searchMessages} as unknown as ServerRepository;
  return {
    searchMessages: (
      query: string,
      author?: string,
      limit?: number,
      offset?: number,
    ) => repository.searchMessages('dv', query, author, limit, offset),
    searchMessagesMock: searchMessages,
  };
}

describe('useMessageSearchViewModel', () => {
  it('ejecuta la búsqueda con texto y autor', async () => {
    const {searchMessages, searchMessagesMock} = buildRepository();
    const {result: viewModel} = await renderHook(() =>
      useMessageSearchViewModel({searchMessages}),
    );

    await act(async () => {
      viewModel.current.setQuery('hola');
      viewModel.current.setAuthor('mateo');
    });
    await act(async () => {
      await viewModel.current.search();
    });

    await waitFor(() => expect(viewModel.current.results).toEqual([result]));
    expect(searchMessagesMock).toHaveBeenCalledWith(
      'dv',
      'hola',
      'mateo',
      MESSAGE_SEARCH_PAGE_SIZE,
      0,
    );
    expect(viewModel.current.hasSearched).toBe(true);
    expect(viewModel.current.page).toBe(1);
    expect(viewModel.current.total).toBe(1);
    expect(viewModel.current.totalPages).toBe(1);
  });

  it('pagina los resultados y vuelve al tope con una búsqueda nueva', async () => {
    const {searchMessages, searchMessagesMock} = buildRepository(45);
    const {result: viewModel} = await renderHook(() =>
      useMessageSearchViewModel({searchMessages}),
    );

    await act(async () => {
      viewModel.current.setQuery('hola');
    });
    await act(async () => {
      await viewModel.current.search();
    });
    expect(viewModel.current.totalPages).toBe(3);

    await act(async () => {
      viewModel.current.goToPage(2);
    });

    await waitFor(() => expect(viewModel.current.page).toBe(2));
    expect(searchMessagesMock).toHaveBeenLastCalledWith(
      'dv',
      'hola',
      undefined,
      MESSAGE_SEARCH_PAGE_SIZE,
      MESSAGE_SEARCH_PAGE_SIZE,
    );

    await act(async () => {
      await viewModel.current.search();
    });
    await waitFor(() => expect(viewModel.current.page).toBe(1));
    expect(searchMessagesMock).toHaveBeenLastCalledWith(
      'dv',
      'hola',
      undefined,
      MESSAGE_SEARCH_PAGE_SIZE,
      0,
    );
  });

  it('no consulta sin texto ni autor', async () => {
    const {searchMessages, searchMessagesMock} = buildRepository();
    const {result: viewModel} = await renderHook(() =>
      useMessageSearchViewModel({searchMessages}),
    );

    await act(async () => {
      await viewModel.current.search();
    });

    expect(searchMessagesMock).not.toHaveBeenCalled();
    expect(viewModel.current.error).toBe(
      'Ingresá un texto o elegí un autor para buscar.',
    );
    expect(viewModel.current.hasSearched).toBe(false);
  });

  it('refleja una búsqueda sin resultados', async () => {
    const searchMessages = jest.fn().mockResolvedValue({items: [], total: 0});
    const {result: viewModel} = await renderHook(() =>
      useMessageSearchViewModel({searchMessages}),
    );

    await act(async () => {
      viewModel.current.setQuery('inexistente');
    });
    await act(async () => {
      await viewModel.current.search();
    });

    expect(viewModel.current.results).toEqual([]);
    expect(viewModel.current.total).toBe(0);
    expect(viewModel.current.hasSearched).toBe(true);
    expect(viewModel.current.error).toBeNull();
  });

  it('repite la búsqueda desde la página 1 al cambiar el autor', async () => {
    const {searchMessages, searchMessagesMock} = buildRepository(45);
    const {result: viewModel} = await renderHook(() =>
      useMessageSearchViewModel({searchMessages}),
    );

    await act(async () => {
      viewModel.current.setQuery('hola');
    });
    await act(async () => {
      await viewModel.current.search();
    });
    await act(async () => {
      viewModel.current.goToPage(2);
    });
    await waitFor(() => expect(viewModel.current.page).toBe(2));
    searchMessagesMock.mockClear();

    await act(async () => {
      viewModel.current.setAuthor('mateo');
    });

    await waitFor(() =>
      expect(searchMessagesMock).toHaveBeenCalledWith(
        'dv',
        'hola',
        'mateo',
        MESSAGE_SEARCH_PAGE_SIZE,
        0,
      ),
    );
    expect(viewModel.current.page).toBe(1);
  });

  it('muestra un error de red y limpia los resultados', async () => {
    const searchMessages = jest.fn().mockRejectedValue(new Error('boom'));
    const {result: viewModel} = await renderHook(() =>
      useMessageSearchViewModel({searchMessages}),
    );

    await act(async () => {
      viewModel.current.setQuery('hola');
    });
    await act(async () => {
      await viewModel.current.search();
    });

    expect(viewModel.current.results).toEqual([]);
    expect(viewModel.current.error).toBe('No se pudieron buscar los mensajes.');
    expect(viewModel.current.loading).toBe(false);
  });
});
