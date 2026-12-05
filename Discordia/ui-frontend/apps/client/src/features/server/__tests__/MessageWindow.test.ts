import {createMessageWindow, updateMessageWindow} from '../model/MessageWindow';
import type {ChatMessage} from '../model/ServerModel';

function message(seq: number): ChatMessage {
  return {
    id: `m${seq}`,
    authorId: 'ana',
    authorName: 'ana',
    authorInitials: 'AN',
    authorColor: '#3B82F6',
    text: `Mensaje ${seq}`,
    time: '10:00',
    seq,
  };
}

function oldResultWindow() {
  const window = createMessageWindow();
  window.publish(
    [message(1), message(2), message(3)],
    {nextBefore: 1, nextAfter: 3, latestKnownSeq: 3, hasNewer: true},
    0,
    3,
  );
  return window;
}

describe('updateMessageWindow', () => {
  it('conserva el aviso de mensajes nuevos al actualizar la ventana', () => {
    const window = oldResultWindow();

    updateMessageWindow(window, current => current);

    expect(window.value.meta?.hasNewer).toBe(true);
  });

  it('conserva el aviso al prependear mensajes anteriores', () => {
    const window = oldResultWindow();

    updateMessageWindow(window, current => [message(0), ...current]);

    expect(window.value.meta?.hasNewer).toBe(true);
    expect(window.value.items.map(item => item.seq)).toEqual([0, 1, 2, 3]);
  });

  it('marca mensajes nuevos cuando la ventana se llena y descarta el extremo nuevo', () => {
    const window = createMessageWindow();
    window.publish(
      Array.from({length: 100}, (_, index) => message(index + 1)),
      {nextBefore: 1, nextAfter: 100, latestKnownSeq: 100, hasNewer: false},
      0,
      100,
    );

    updateMessageWindow(window, current => [message(0), ...current]);

    expect(window.value.meta?.hasNewer).toBe(true);
  });
});
