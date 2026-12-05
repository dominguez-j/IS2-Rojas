import React from 'react';
import {fireEvent, render} from '@testing-library/react-native';

import {ScrollIndicator} from '../ScrollIndicator';

describe('ScrollIndicator', () => {
  it('no renderiza la pista cuando el contenido no desborda', async () => {
    const result = await render(
      <ScrollIndicator trackHeight={100} thumbFraction={1} thumbOffset={0} />,
    );

    expect(result.toJSON()).toBeNull();
  });

  it('renderiza la pista cuando el contenido se puede desplazar', async () => {
    const result = await render(
      <ScrollIndicator
        trackHeight={0}
        thumbFraction={0.5}
        thumbOffset={0}
        testID="scroll-indicator"
      />,
    );

    const track = result.getByTestId('scroll-indicator');
    expect(track).toBeOnTheScreen();

    await fireEvent(track, 'layout', {
      nativeEvent: {layout: {width: 8, height: 100, x: 0, y: 0}},
    });

    expect(result.toJSON()).not.toBeNull();
  });

  it('permite ajustar el ancho de la pista y el thumb', async () => {
    const result = await render(
      <ScrollIndicator
        trackHeight={0}
        thumbFraction={0.5}
        thumbOffset={0}
        indicatorWidth={4}
        testID="narrow-scroll-indicator"
      />,
    );

    expect(result.getByTestId('narrow-scroll-indicator').props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({width: 4})]),
    );

    await result.rerender(
      <ScrollIndicator
        trackHeight={100}
        thumbFraction={0.5}
        thumbOffset={0}
        indicatorWidth={4}
        testID="narrow-scroll-indicator"
      />,
    );

    expect(
      result.getByTestId('narrow-scroll-indicator-thumb').props.style,
    ).toEqual(expect.arrayContaining([expect.objectContaining({width: 4})]));
  });
});
