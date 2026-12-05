/** @jest-environment jsdom */
import {fireEvent, render, screen} from '@testing-library/react-native';
import {FlatList} from 'react-native';
import {MessageList} from '../view/MessageList';

jest.mock(
  '../../../../../../packages/design-system/src/components/scroll/scrollIndicatorInteraction',
  () =>
    jest.requireActual(
      '../../../../../../packages/design-system/src/components/scroll/scrollIndicatorInteraction.web',
    ),
);

it('arrastra la scrollbar con mouse y deja de forzar el final mientras crece el contenido', async () => {
  const scrollSpy = jest
    .spyOn(FlatList.prototype, 'scrollToOffset')
    .mockImplementation(() => {});
  await render(
    <MessageList
      channel={null}
      messages={[
        {
          id: 'm1',
          authorId: 'ana',
          authorName: 'Ana',
          authorInitials: 'A',
          authorColor: '#123456',
          text: 'Mensaje',
          time: '10:00',
        },
      ]}
    />,
  );
  const list = screen.getByTestId('message-list');
  await fireEvent(list, 'layout', {
    nativeEvent: {layout: {height: 200, width: 300, x: 0, y: 0}},
  });
  await fireEvent(list, 'contentSizeChange', 300, 600);
  const track = screen.getByTestId('message-list-scroll-indicator');
  await fireEvent(track, 'layout', {
    nativeEvent: {layout: {height: 200, width: 8, x: 0, y: 0}},
  });
  await fireEvent(
    screen.getByTestId('message-list-scroll-indicator-thumb'),
    'mouseDown',
    {clientY: 0, preventDefault: jest.fn()},
  );
  window.dispatchEvent(new MouseEvent('mousemove', {clientY: 50}));
  expect(scrollSpy).toHaveBeenLastCalledWith({offset: 150, animated: false});
  window.dispatchEvent(new MouseEvent('mouseup'));
  scrollSpy.mockClear();
  await fireEvent(list, 'contentSizeChange', 300, 900);
  expect(scrollSpy).not.toHaveBeenCalled();
  scrollSpy.mockRestore();
});
