import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {FlatList, StyleSheet} from 'react-native';

import type {Channel, ChatMessage} from '../model/ServerModel';
import {MessageList} from '../view/MessageList';

const messages: ChatMessage[] = Array.from({length: 12}, (_, index) => ({
  id: `message-${index}`,
  authorId: `user-${index}`,
  authorName: `User ${index}`,
  authorInitials: 'US',
  authorColor: '#3B82F6',
  text: `Message ${index}`,
  time: '10:00',
  isCurrentUser: false,
}));

describe('MessageList', () => {
  it('oculta la barra nativa y muestra el indicador propio cuando hay overflow', async () => {
    await render(<MessageList channel={null} messages={messages} />);

    const list = screen.getByTestId('message-list');
    expect(list.props.showsVerticalScrollIndicator).toBe(false);

    await fireEvent(list, 'layout', {
      nativeEvent: {layout: {width: 300, height: 120, x: 0, y: 0}},
    });
    await fireEvent(list, 'contentSizeChange', 300, 600);

    const indicator = screen.getByTestId('message-list-scroll-indicator');
    await fireEvent(indicator, 'layout', {
      nativeEvent: {layout: {width: 8, height: 120, x: 0, y: 0}},
    });

    expect(
      screen.getByTestId('message-list-scroll-indicator-thumb'),
    ).toBeOnTheScreen();
  });

  it('resalta la fila del mensaje buscado', async () => {
    await render(
      <MessageList
        channel={null}
        messages={messages}
        highlightedMessageId={messages[1]!.id}
      />,
    );

    const highlighted = screen.getByTestId(`message-row-${messages[1]!.id}`);
    expect(highlighted.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#13251E'}),
      ]),
    );
  });

  it('carga automáticamente al llegar al tope superior o inferior', async () => {
    const onLoadOlder = jest.fn();
    const onLoadNewer = jest.fn();
    await render(
      <MessageList
        channel={null}
        messages={messages}
        hasOlder
        onLoadOlder={onLoadOlder}
        hasNewer
        onLoadNewer={onLoadNewer}
      />,
    );

    const list = screen.getByTestId('message-list');
    await fireEvent(list, 'layout', {
      nativeEvent: {layout: {width: 300, height: 200, x: 0, y: 0}},
    });
    await fireEvent(list, 'contentSizeChange', 300, 600);

    await fireEvent.scroll(list, {
      nativeEvent: {contentOffset: {y: 300}},
    });
    await fireEvent.scroll(list, {
      nativeEvent: {contentOffset: {y: 10}},
    });
    expect(onLoadOlder).toHaveBeenCalledTimes(1);

    await fireEvent.scroll(list, {
      nativeEvent: {contentOffset: {y: 450}},
    });
    expect(onLoadNewer).toHaveBeenCalledTimes(1);
  });

  it('permite volver a los mensajes recientes desde un resultado viejo', async () => {
    const onJumpToLatest = jest.fn();
    await render(
      <MessageList
        channel={null}
        messages={messages}
        hasNewer
        onJumpToLatest={onJumpToLatest}
      />,
    );

    expect(screen.getByTestId('message-newer-banner')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('jump-to-latest-messages'));

    expect(onJumpToLatest).toHaveBeenCalledTimes(1);
  });

  it('no repite avatar ni autor en mensajes consecutivos del mismo autor', async () => {
    const consecutive: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'g1',
        authorId: 'same',
        authorName: 'Fede',
        authorInitials: 'FE',
        text: 'primero',
      },
      {
        ...messages[0]!,
        id: 'g2',
        authorId: 'same',
        authorName: 'Fede',
        authorInitials: 'FE',
        text: 'segundo',
      },
    ];

    await render(<MessageList channel={null} messages={consecutive} />);

    expect(screen.getByText('primero')).toBeOnTheScreen();
    expect(screen.getByText('segundo')).toBeOnTheScreen();
    expect(screen.getAllByText('Fede')).toHaveLength(1);
  });

  it('no agrupa mensajes del mismo autor separados por más de un minuto', async () => {
    const separated: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'g1',
        authorId: 'same',
        authorName: 'Fede',
        authorInitials: 'FE',
        text: 'primero',
        timestamp: Date.parse('2026-11-03T15:00:00Z'),
      },
      {
        ...messages[0]!,
        id: 'g2',
        authorId: 'same',
        authorName: 'Fede',
        authorInitials: 'FE',
        text: 'segundo',
        timestamp: Date.parse('2026-11-03T15:02:00Z'),
      },
    ];

    await render(<MessageList channel={null} messages={separated} />);

    expect(screen.getAllByText('Fede')).toHaveLength(2);
  });

  it('agrupa mensajes del mismo autor dentro de la tolerancia de un minuto', async () => {
    const grouped: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'g1',
        authorId: 'same',
        authorName: 'Fede',
        authorInitials: 'FE',
        text: 'primero',
        timestamp: Date.parse('2026-11-03T15:00:00Z'),
      },
      {
        ...messages[0]!,
        id: 'g2',
        authorId: 'same',
        authorName: 'Fede',
        authorInitials: 'FE',
        text: 'segundo',
        timestamp: Date.parse('2026-11-03T15:01:00Z'),
      },
    ];

    await render(<MessageList channel={null} messages={grouped} />);

    expect(screen.getAllByText('Fede')).toHaveLength(1);
  });

  it('agrupa los mensajes propios aunque el pendiente use otro authorId', async () => {
    const own: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'own-1',
        authorId: 'chon',
        isCurrentUser: true,
        text: 'uno',
      },
      {
        ...messages[0]!,
        id: 'pending-1',
        authorId: 'profile-1',
        isCurrentUser: true,
        pending: true,
        text: 'dos',
      },
    ];

    await render(<MessageList channel={null} messages={own} />);

    expect(screen.getAllByText('User 0')).toHaveLength(1);
    expect(screen.getByText('uno')).toBeOnTheScreen();
    expect(screen.getByText('dos')).toBeOnTheScreen();
  });

  it('el disparador agrupado cabe en la altura de una línea', async () => {
    const own: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'o1',
        authorId: 'me',
        isCurrentUser: true,
        text: 'uno',
      },
      {
        ...messages[0]!,
        id: 'o2',
        authorId: 'me',
        isCurrentUser: true,
        text: 'dos',
      },
    ];

    await render(
      <MessageList
        channel={null}
        messages={own}
        onMessageActions={{onEdit: jest.fn(), onDelete: jest.fn()}}
      />,
    );

    const actions = screen.getByTestId('message-inline-actions-o2');
    // El disparador no puede invadir la fila anterior ni crecer más que la línea.
    expect(actions.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({position: 'absolute', zIndex: 1}),
        expect.objectContaining({top: 0, maxHeight: 22, maxWidth: 22}),
      ]),
    );
    expect(
      StyleSheet.flatten(screen.getByTestId('message-actions-o2').props.style),
    ).toMatchObject({width: 22, height: 22});
  });

  it('centra el menú con la primera línea del mensaje', async () => {
    const own: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'p1',
        authorId: 'me',
        isCurrentUser: true,
        text: 'uno',
      },
      {
        ...messages[0]!,
        id: 'p2',
        authorId: 'me',
        isCurrentUser: true,
        text: 'dos',
      },
    ];

    await render(
      <MessageList
        channel={null}
        messages={own}
        onMessageActions={{onEdit: jest.fn(), onDelete: jest.fn()}}
      />,
    );

    // Con cabecera, el disparador de 32px cabe centrado en el bloque de 40px.
    const first = screen.getByTestId('message-inline-actions-p1');
    expect(first.props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({top: 4})]),
    );
  });

  it('abre el menú del segundo de dos mensajes propios consecutivos', async () => {
    const onDelete = jest.fn();
    const own: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 'g1',
        authorId: 'me',
        isCurrentUser: true,
        text: 'primero',
      },
      {
        ...messages[0]!,
        id: 'g2',
        authorId: 'me',
        isCurrentUser: true,
        text: 'segundo',
      },
    ];

    await render(
      <MessageList
        channel={null}
        messages={own}
        onMessageActions={{onEdit: jest.fn(), onDelete}}
      />,
    );

    await fireEvent(screen.getByText('segundo'), 'hoverIn');
    await fireEvent.press(screen.getByTestId('message-actions-g2'));
    await fireEvent.press(screen.getByLabelText('Eliminar mensaje'));

    expect(onDelete).toHaveBeenCalledWith(expect.objectContaining({id: 'g2'}));
  });

  it('permite borrar mensajes ajenos con manage_messages y no editarlos', async () => {
    const onDelete = jest.fn();
    const other: ChatMessage[] = [
      {...messages[0]!, id: 'x1', authorId: 'otro', isCurrentUser: false},
    ];

    await render(
      <MessageList
        channel={null}
        messages={other}
        canManageMessages
        onMessageActions={{onEdit: jest.fn(), onDelete}}
      />,
    );

    // Con hover se revela el menú; el popover queda oculto hasta abrirlo.
    await fireEvent(screen.getByText('Message 0'), 'hoverIn');
    expect(screen.queryByLabelText('Eliminar mensaje')).toBeNull();

    await fireEvent.press(screen.getByTestId('message-actions-x1'));

    expect(screen.queryByLabelText('Editar mensaje')).toBeNull();
    await fireEvent.press(screen.getByLabelText('Eliminar mensaje'));
    expect(onDelete).toHaveBeenCalledWith(expect.objectContaining({id: 'x1'}));
  });

  it('muestra que está yendo al mensaje buscado mientras carga', async () => {
    const {rerender} = await render(
      <MessageList channel={null} messages={messages} jumpingToMessage />,
    );

    expect(screen.getByTestId('message-jump-indicator')).toBeOnTheScreen();
    expect(screen.getByText('Yendo al mensaje…')).toBeOnTheScreen();

    await rerender(<MessageList channel={null} messages={messages} />);

    expect(screen.queryByTestId('message-jump-indicator')).toBeNull();
  });

  describe('en táctil (sin hover)', () => {
    const own: ChatMessage[] = [
      {
        ...messages[0]!,
        id: 't1',
        authorId: 'me',
        isCurrentUser: true,
        text: 'uno',
      },
      {
        ...messages[0]!,
        id: 't2',
        authorId: 'me',
        isCurrentUser: true,
        text: 'dos',
      },
    ];
    const opacityOf = (id: string) =>
      StyleSheet.flatten(
        screen.getByTestId(`message-inline-actions-${id}`).props.style,
      ).opacity;

    it('no muestra los tres puntos hasta mantener apretado el mensaje', async () => {
      await render(
        <MessageList
          channel={null}
          messages={own}
          onMessageActions={{onEdit: jest.fn(), onDelete: jest.fn()}}
        />,
      );

      expect(opacityOf('t1')).toBe(0);
      expect(opacityOf('t2')).toBe(0);
    });

    it('al mantener apretado abre el menú para editar ese mensaje', async () => {
      const onEdit = jest.fn();
      await render(
        <MessageList
          channel={null}
          messages={own}
          onMessageActions={{onEdit, onDelete: jest.fn()}}
        />,
      );

      await fireEvent(screen.getByTestId('message-row-t2'), 'longPress');

      expect(opacityOf('t2')).toBe(1);
      expect(opacityOf('t1')).toBe(0);
      await fireEvent.press(screen.getByLabelText('Editar mensaje'));
      expect(screen.getByTestId('message-edit-input-t2')).toBeOnTheScreen();
    });

    it('tocar otro mensaje vuelve a ocultar las acciones', async () => {
      await render(
        <MessageList
          channel={null}
          messages={own}
          onMessageActions={{onEdit: jest.fn(), onDelete: jest.fn()}}
        />,
      );

      await fireEvent(screen.getByTestId('message-row-t1'), 'longPress');
      await fireEvent.press(
        screen.getByLabelText('Cerrar opciones del mensaje'),
      );
      expect(opacityOf('t1')).toBe(1);

      await fireEvent.press(screen.getByTestId('message-row-t2'));

      expect(opacityOf('t1')).toBe(0);
    });
  });

  it('desde el menú propio se edita en línea y se elimina', async () => {
    const onEdit = jest.fn();
    const onDelete = jest.fn();
    const own: ChatMessage[] = [
      {...messages[0]!, id: 'o1', authorId: 'me', isCurrentUser: true},
    ];

    await render(
      <MessageList
        channel={null}
        messages={own}
        onMessageActions={{onEdit, onDelete}}
      />,
    );

    await fireEvent(screen.getByText('Message 0'), 'hoverIn');
    await fireEvent.press(screen.getByTestId('message-actions-o1'));
    await fireEvent.press(screen.getByLabelText('Eliminar mensaje'));
    expect(onDelete).toHaveBeenCalledWith(expect.objectContaining({id: 'o1'}));

    await fireEvent.press(screen.getByTestId('message-actions-o1'));
    await fireEvent.press(screen.getByLabelText('Editar mensaje'));
    await fireEvent.changeText(
      screen.getByDisplayValue('Message 0'),
      '  Editado  ',
    );
    await fireEvent.press(screen.getByLabelText('Guardar edición'));

    expect(onEdit).toHaveBeenCalledWith(
      expect.objectContaining({id: 'o1', text: 'Message 0'}),
      'Editado',
    );
    expect(screen.queryByTestId('message-edit-input-o1')).toBeNull();
  });

  describe('edición en línea', () => {
    const own: ChatMessage[] = [
      {...messages[0]!, id: 'o1', authorId: 'me', isCurrentUser: true},
    ];

    async function startEditing(onEdit: jest.Mock) {
      await render(
        <MessageList
          channel={null}
          messages={own}
          onMessageActions={{onEdit, onDelete: jest.fn()}}
        />,
      );
      await fireEvent(screen.getByText('Message 0'), 'hoverIn');
      await fireEvent.press(screen.getByTestId('message-actions-o1'));
      await fireEvent.press(screen.getByLabelText('Editar mensaje'));
    }

    it('cancelar descarta el cambio sin guardarlo', async () => {
      const onEdit = jest.fn();
      await startEditing(onEdit);

      await fireEvent.changeText(
        screen.getByTestId('message-edit-input-o1'),
        'otro',
      );
      await fireEvent.press(screen.getByLabelText('Cancelar edición'));

      expect(onEdit).not.toHaveBeenCalled();
      expect(screen.getByText('Message 0')).toBeTruthy();
    });

    it('no guarda si el texto queda vacío o igual', async () => {
      const onEdit = jest.fn();
      await startEditing(onEdit);

      await fireEvent.changeText(
        screen.getByTestId('message-edit-input-o1'),
        '   ',
      );
      await fireEvent.press(screen.getByLabelText('Guardar edición'));

      expect(onEdit).not.toHaveBeenCalled();
      expect(screen.queryByTestId('message-edit-input-o1')).toBeNull();
    });

    it('queda abierta para reintentar si no se pudo guardar', async () => {
      const onEdit = jest.fn().mockResolvedValue(false);
      await startEditing(onEdit);

      await fireEvent.changeText(
        screen.getByTestId('message-edit-input-o1'),
        'Editado',
      );
      await fireEvent.press(screen.getByLabelText('Guardar edición'));

      expect(onEdit).toHaveBeenCalledTimes(1);
      expect(screen.getByDisplayValue('Editado')).toBeTruthy();
    });

    it('limita el texto al máximo de un mensaje', async () => {
      await startEditing(jest.fn());

      expect(screen.getByTestId('message-edit-input-o1').props.maxLength).toBe(
        2000,
      );
    });
  });

  it('marca los mensajes editados', async () => {
    await render(
      <MessageList
        channel={null}
        messages={[{...messages[0]!, editedAt: 'Hoy a las 10:30'}]}
      />,
    );

    expect(screen.getByLabelText('Editado Hoy a las 10:30')).toBeTruthy();
  });

  it('no muestra acciones en mensajes ajenos sin permisos', async () => {
    const other: ChatMessage[] = [
      {...messages[0]!, id: 'x1', authorId: 'otro', isCurrentUser: false},
    ];

    await render(
      <MessageList
        channel={null}
        messages={other}
        onMessageActions={{onEdit: jest.fn(), onDelete: jest.fn()}}
      />,
    );

    expect(screen.queryByTestId('message-inline-actions-x1')).toBeNull();
    expect(screen.queryByLabelText('Eliminar mensaje')).toBeNull();
  });

  it('baja automáticamente al final cuando llega un mensaje', async () => {
    const scrollSpy = jest
      .spyOn(FlatList.prototype, 'scrollToOffset')
      .mockImplementation(() => {});
    const {rerender} = await render(
      <MessageList channel={null} messages={[messages[0]!]} />,
    );
    const list = screen.getByTestId('message-list');

    await fireEvent(list, 'contentSizeChange', 300, 600);
    expect(scrollSpy).toHaveBeenLastCalledWith({offset: 600, animated: false});

    await rerender(
      <MessageList channel={null} messages={[messages[0]!, messages[1]!]} />,
    );
    await fireEvent(list, 'contentSizeChange', 300, 700);

    expect(scrollSpy).toHaveBeenLastCalledWith({offset: 700, animated: true});
    scrollSpy.mockRestore();
  });

  it('muestra el botón para cargar mensajes anteriores y lo oculta si no hay', async () => {
    const onLoadOlder = jest.fn();
    const {rerender} = await render(
      <MessageList
        channel={null}
        messages={messages}
        hasOlder
        onLoadOlder={onLoadOlder}
      />,
    );

    await fireEvent.press(screen.getByTestId('load-older-messages'));
    await waitFor(() => expect(onLoadOlder).toHaveBeenCalledTimes(1));

    await rerender(
      <MessageList channel={null} messages={messages} hasOlder={false} />,
    );
    expect(screen.queryByTestId('load-older-messages')).not.toBeOnTheScreen();
  });

  it('muestra el estado de carga del botón de mensajes anteriores', async () => {
    const onLoadOlder = jest.fn();
    await render(
      <MessageList
        channel={null}
        messages={messages}
        hasOlder
        loadingOlder
        onLoadOlder={onLoadOlder}
      />,
    );

    expect(screen.getByText('Cargando...')).toBeOnTheScreen();
    expect(screen.getByTestId('message-loading-older')).toBeOnTheScreen();
    expect(
      screen.getByTestId('load-older-messages').props.accessibilityState,
    ).toMatchObject({disabled: true});
  });

  it('conserva la posición del scroll al prependear mensajes anteriores', async () => {
    const scrollSpy = jest
      .spyOn(FlatList.prototype, 'scrollToOffset')
      .mockImplementation(() => {});
    const {rerender} = await render(
      <MessageList channel={null} messages={[messages[0]!]} />,
    );
    const list = screen.getByTestId('message-list');

    await fireEvent(list, 'contentSizeChange', 300, 600);
    scrollSpy.mockClear();

    await rerender(
      <MessageList channel={null} messages={[messages[11]!, messages[0]!]} />,
    );
    await fireEvent(list, 'contentSizeChange', 300, 700);

    expect(scrollSpy).toHaveBeenCalledWith({offset: 100, animated: false});
    expect(scrollSpy).not.toHaveBeenCalledWith(
      expect.objectContaining({offset: 700}),
    );
    scrollSpy.mockRestore();
  });

  it('muestra el comienzo del canal solo cuando no quedan mensajes anteriores', async () => {
    const channel: Channel = {
      id: 'general',
      name: 'general',
      kind: 'text',
      index: 0,
    };
    const {rerender} = await render(
      <MessageList
        channel={channel}
        messages={messages}
        hasOlder
        onLoadOlder={jest.fn()}
      />,
    );

    expect(screen.getByTestId('load-older-messages')).toBeOnTheScreen();
    expect(
      screen.queryByText('Este es el comienzo del canal #general.'),
    ).not.toBeOnTheScreen();

    await rerender(
      <MessageList channel={channel} messages={messages} hasOlder={false} />,
    );

    expect(screen.queryByTestId('load-older-messages')).not.toBeOnTheScreen();
    expect(
      screen.getByText('Este es el comienzo del canal #general.'),
    ).toBeOnTheScreen();
  });

  it('acumula varios avisos de altura al prependear sin soltar el ancla', async () => {
    const scrollSpy = jest
      .spyOn(FlatList.prototype, 'scrollToOffset')
      .mockImplementation(() => {});
    const {rerender} = await render(
      <MessageList channel={null} messages={[messages[0]!]} />,
    );
    const list = screen.getByTestId('message-list');

    await fireEvent(list, 'contentSizeChange', 300, 600);
    scrollSpy.mockClear();

    await rerender(
      <MessageList channel={null} messages={[messages[11]!, messages[0]!]} />,
    );
    await fireEvent(list, 'contentSizeChange', 300, 700);
    await fireEvent(list, 'contentSizeChange', 300, 760);

    expect(scrollSpy).toHaveBeenLastCalledWith({offset: 160, animated: false});
    expect(scrollSpy).not.toHaveBeenCalledWith(
      expect.objectContaining({offset: 760}),
    );
    scrollSpy.mockRestore();
  });

  it('marca los mensajes pendientes como enviándose', async () => {
    await render(
      <MessageList
        channel={null}
        messages={[
          {
            ...messages[0]!,
            id: 'pending-1',
            isCurrentUser: true,
            pending: true,
            text: 'Hola',
          },
        ]}
      />,
    );

    expect(screen.getByText('Enviando…')).toBeOnTheScreen();
    expect(screen.getByText('Hola')).toBeOnTheScreen();
  });
});

it('conserva el texto cacheado mientras muestra la carga del historial, sin animación', async () => {
  await render(
    <MessageList channel={null} messages={[messages[0]!]} loadingHistory />,
  );
  expect(screen.getByText('Message 0')).toBeOnTheScreen();
  expect(screen.getByTestId('message-history-loading')).toHaveTextContent(
    'Cargando...',
  );
});

it('sigue los mensajes más nuevos durante las mediciones progresivas de filas y avatares', async () => {
  const scrollSpy = jest
    .spyOn(FlatList.prototype, 'scrollToOffset')
    .mockImplementation(() => {});
  await render(<MessageList channel={null} messages={messages} />);
  const list = screen.getByTestId('message-list');
  await fireEvent(list, 'contentSizeChange', 300, 600);
  await fireEvent(list, 'contentSizeChange', 300, 900);
  await fireEvent(list, 'contentSizeChange', 300, 1200);
  expect(scrollSpy).toHaveBeenLastCalledWith({offset: 1200, animated: false});
  scrollSpy.mockRestore();
});

it('respeta el scroll manual mientras llegan imágenes y vuelve a seguir el final al llegar abajo', async () => {
  const scrollSpy = jest
    .spyOn(FlatList.prototype, 'scrollToOffset')
    .mockImplementation(() => {});
  await render(<MessageList channel={null} messages={messages} />);
  const list = screen.getByTestId('message-list');
  await fireEvent(list, 'contentSizeChange', 300, 600);
  await fireEvent(list, 'scrollBeginDrag');
  await fireEvent.scroll(list, {
    nativeEvent: {
      contentOffset: {y: 100},
      contentSize: {height: 600, width: 300},
      layoutMeasurement: {height: 200, width: 300},
    },
  });
  scrollSpy.mockClear();
  await fireEvent(list, 'contentSizeChange', 300, 700);
  expect(scrollSpy).not.toHaveBeenCalled();
  await fireEvent.scroll(list, {
    nativeEvent: {
      contentOffset: {y: 500},
      contentSize: {height: 700, width: 300},
      layoutMeasurement: {height: 200, width: 300},
    },
  });
  await fireEvent(list, 'contentSizeChange', 300, 800);
  expect(scrollSpy).toHaveBeenLastCalledWith({offset: 800, animated: false});
  scrollSpy.mockRestore();
});

it('el indicador de carga inicial y el de paginación comparten aspecto y centrado', async () => {
  const {rerender} = await render(
    <MessageList channel={null} messages={messages} loadingHistory />,
  );
  const initial = screen.getByTestId('message-history-loading');
  const initialStyle = StyleSheet.flatten(initial.props.style);
  expect(initialStyle).toMatchObject({
    alignSelf: 'center',
    paddingHorizontal: 16,
    paddingVertical: 8,
  });
  expect(initial.props.accessibilityState.disabled).toBe(true);
  await rerender(
    <MessageList
      channel={null}
      messages={messages}
      hasOlder
      loadingOlder
      onLoadOlder={jest.fn()}
    />,
  );
  expect(
    StyleSheet.flatten(screen.getByTestId('load-older-messages').props.style),
  ).toEqual(initialStyle);
  expect(screen.getByText('Cargando...')).toBeOnTheScreen();
});

it('un mensaje ajeno nuevo no arrastra al final a quien está leyendo mensajes anteriores', async () => {
  const scrollSpy = jest
    .spyOn(FlatList.prototype, 'scrollToOffset')
    .mockImplementation(() => {});
  const {rerender} = await render(
    <MessageList channel={null} messages={[messages[0]!]} />,
  );
  const list = screen.getByTestId('message-list');
  await fireEvent(list, 'contentSizeChange', 300, 600);
  await fireEvent(list, 'scrollBeginDrag');
  scrollSpy.mockClear();
  await rerender(
    <MessageList channel={null} messages={[messages[0]!, messages[1]!]} />,
  );
  await fireEvent(list, 'contentSizeChange', 300, 700);
  expect(scrollSpy).not.toHaveBeenCalled();
  scrollSpy.mockRestore();
});

it('permite ampliar desde la caché mientras se está refrescando el historial', async () => {
  const loadOlder = jest.fn();
  await render(
    <MessageList
      channel={null}
      messages={messages}
      loadingHistory
      hasOlder
      onLoadOlder={loadOlder}
    />,
  );
  expect(
    screen.getByTestId('load-older-messages').props.accessibilityState.disabled,
  ).toBe(false);
  await fireEvent.press(screen.getByTestId('load-older-messages'));
  await waitFor(() => expect(loadOlder).toHaveBeenCalledTimes(1));
});

it('al cambiar entre canales del mismo alto se posiciona al final sin esperar otra medición', async () => {
  const scrollSpy = jest
    .spyOn(FlatList.prototype, 'scrollToOffset')
    .mockImplementation(() => {});
  const channel: Channel = {id: 'c1', name: 'Uno', kind: 'text', index: 0};
  const {rerender} = await render(
    <MessageList channel={channel} messages={messages} />,
  );
  await fireEvent(
    screen.getByTestId('message-list'),
    'contentSizeChange',
    300,
    1000,
  );
  scrollSpy.mockClear();
  await rerender(
    <MessageList
      channel={{...channel, id: 'c2'}}
      messages={messages.map(item => ({...item, id: 'next-' + item.id}))}
    />,
  );
  expect(scrollSpy).toHaveBeenLastCalledWith({offset: 1000, animated: false});
  scrollSpy.mockRestore();
});

it('renderiza los treinta mensajes calientes en el primer lote, incluido el más nuevo', async () => {
  const warmMessages = Array.from({length: 30}, (_, i) => ({
    ...messages[0]!,
    id: 'warm-' + i,
    text: 'Mensaje caliente ' + i,
  }));
  await render(<MessageList channel={null} messages={warmMessages} />);
  expect(screen.getByText('Mensaje caliente 29')).toBeOnTheScreen();
  expect(screen.getAllByText(/^Mensaje caliente /)).toHaveLength(30);
});

describe('MessageList menciones propias', () => {
  it('resalta permanentemente un mensaje que menciona al usuario', async () => {
    const mentioned: ChatMessage = {
      ...messages[0]!,
      mentions: [{kind: 'user', target: 'lucia'}],
    };

    await render(
      <MessageList
        channel={null}
        messages={[mentioned]}
        currentUsername="lucia"
        currentUserRoleNames={[]}
      />,
    );

    const row = screen.getByTestId(`message-row-${mentioned.id}`);
    expect(row.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#2A161C'}),
      ]),
    );
  });

  it('muestra el alias visible de una mención de usuario', async () => {
    const mentioned: ChatMessage = {
      ...messages[0]!,
      text: 'hola @mateo',
      mentions: [{kind: 'user', target: 'mateo'}],
    };

    await render(
      <MessageList
        channel={null}
        messages={[mentioned]}
        mentionAliases={{mateo: 'Mateo Pérez'}}
      />,
    );

    expect(screen.getByText('@Mateo Pérez')).toBeOnTheScreen();
  });

  it('resalta un mensaje que menciona un rol del usuario', async () => {
    const mentioned: ChatMessage = {
      ...messages[0]!,
      mentions: [{kind: 'role', target: 'Moderador'}],
    };

    await render(
      <MessageList
        channel={null}
        messages={[mentioned]}
        currentUsername="lucia"
        currentUserRoleNames={['Moderador']}
      />,
    );

    expect(
      screen.getByTestId(`message-row-${mentioned.id}`).props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#2A161C'}),
      ]),
    );
  });

  it('no resalta un rol que el usuario no tiene', async () => {
    const mentioned: ChatMessage = {
      ...messages[0]!,
      mentions: [{kind: 'role', target: 'Staff'}],
    };

    await render(
      <MessageList
        channel={null}
        messages={[mentioned]}
        currentUsername="lucia"
        currentUserRoleNames={['Moderador']}
      />,
    );

    expect(
      screen.getByTestId(`message-row-${mentioned.id}`).props.style,
    ).not.toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#2A161C'}),
      ]),
    );
  });
});

describe('adjuntos en la lista de mensajes', () => {
  const uploadId = '55555555-5555-4555-8555-555555555555';
  const attachment = {
    uploadId,
    filename: 'informe.pdf',
    status: 'pending' as const,
  };
  const onlyFile = {...messages[0]!, text: '', attachment};
  const withText = {
    ...messages[1]!,
    text: 'Te mando el adjunto',
    attachment: {uploadId: 'u-2', status: 'confirmed' as const},
  };

  it('muestra el archivo con y sin texto y permite pedir una descarga pendiente', async () => {
    const onDownload = jest.fn().mockResolvedValue(undefined);
    await render(
      <MessageList
        channel={null}
        messages={[onlyFile, withText]}
        onDownloadAttachment={onDownload}
      />,
    );

    expect(screen.getByText('informe.pdf')).toBeOnTheScreen();
    expect(screen.getByText('Te mando el adjunto')).toBeOnTheScreen();
    expect(
      screen.getByRole('link', {name: 'Descargar Archivo adjunto'}),
    ).toBeOnTheScreen();
    const link = screen.getByRole('link', {name: 'Descargar informe.pdf'});
    expect(link).not.toBeDisabled();
    const stopPropagation = jest.fn();
    await fireEvent.press(link, {stopPropagation});
    expect(onDownload).toHaveBeenCalledWith(uploadId, expect.any(AbortSignal));
    expect(stopPropagation).toHaveBeenCalled();
  });

  it('actualiza el adjunto y aborta una descarga pendiente al retirar el mensaje', async () => {
    let finish: () => void = () => undefined;
    const onDownload = jest.fn(
      () =>
        new Promise<void>(resolve => {
          finish = resolve;
        }),
    );
    const {rerender} = await render(
      <MessageList
        channel={null}
        messages={[onlyFile]}
        onDownloadAttachment={onDownload}
      />,
    );
    const pending = screen.getByRole('link', {name: 'Descargar informe.pdf'});
    expect(pending.props.accessibilityHint).toBe(
      'El archivo puede seguir pendiente',
    );
    await rerender(
      <MessageList
        channel={null}
        messages={[
          {...onlyFile, attachment: {...attachment, status: 'confirmed'}},
        ]}
        onDownloadAttachment={onDownload}
      />,
    );

    await fireEvent.press(
      screen.getByRole('link', {name: 'Descargar informe.pdf'}),
      {
        stopPropagation: jest.fn(),
      },
    );
    expect(
      screen.getByRole('link', {name: 'Descargar informe.pdf'}),
    ).toBeDisabled();
    const signal = (
      onDownload.mock.calls as unknown as [string, AbortSignal][]
    )[0]![1];
    await rerender(
      <MessageList
        channel={null}
        messages={[]}
        onDownloadAttachment={onDownload}
      />,
    );
    expect(signal.aborted).toBe(true);
    await act(async () => finish());
    expect(screen.queryByText('informe.pdf')).toBeNull();
  });
});
