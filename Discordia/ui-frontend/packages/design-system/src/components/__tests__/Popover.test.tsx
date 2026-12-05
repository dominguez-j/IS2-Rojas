import {fireEvent, render, screen} from '@testing-library/react-native';
import {createRef} from 'react';
import {View} from 'react-native';

import {Popover} from '../overlay/Popover';

describe('Popover', () => {
  it('renders above surrounding content and dismisses from the backdrop', async () => {
    const onClose = jest.fn();
    const anchorRef = createRef<View>();
    await render(
      <Popover
        accessibilityLabel="Cerrar menú"
        anchorRef={anchorRef}
        onClose={onClose}
        visible
        testID="test-popover">
        <View testID="popover-content" />
      </Popover>,
    );

    expect(screen.getByTestId('popover-content')).toBeOnTheScreen();
    expect(screen.getByTestId('test-popover').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          position: 'absolute',
          zIndex: 1000,
          elevation: 1000,
        }),
      ]),
    );

    await fireEvent.press(screen.getByTestId('test-popover-backdrop'));
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});
