import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';
import {Platform, Text} from 'react-native';
import type {ScrollView} from 'react-native';

import {CustomScroll} from '../CustomScroll';

describe('CustomScroll', () => {
  it('mide viewport y contenido antes de mostrar el indicador propio', async () => {
    await render(
      <CustomScroll testID="custom-scroll">
        <Text>Lista larga</Text>
      </CustomScroll>,
    );

    const scrollView = screen.getByTestId('custom-scroll');
    await fireEvent(scrollView, 'layout', {
      nativeEvent: {layout: {width: 200, height: 100, x: 0, y: 0}},
    });
    await fireEvent(scrollView, 'contentSizeChange', 200, 300);

    expect(screen.getByTestId('custom-scroll-indicator')).toBeOnTheScreen();
    expect(scrollView.props.showsVerticalScrollIndicator).toBe(false);
    expect(scrollView.props.automaticallyAdjustKeyboardInsets).toBe(
      Platform.OS === 'ios',
    );
  });

  it('usa dimensionamiento intrínseco en contenido acotado por maxHeight', async () => {
    await render(
      <CustomScroll contentSized testID="content-sized-scroll">
        <Text>Perfil</Text>
      </CustomScroll>,
    );

    expect(screen.getByTestId('content-sized-scroll').props.style).toEqual(
      expect.objectContaining({flexGrow: 0, flexShrink: 1}),
    );
  });

  it('renderiza su contenido', async () => {
    await render(
      <CustomScroll>
        <Text>Contenido con scroll</Text>
      </CustomScroll>,
    );
    expect(screen.getByText('Contenido con scroll')).toBeOnTheScreen();
  });

  it('expone el ScrollView al caller mediante scrollRef', async () => {
    const scrollRef = React.createRef<ScrollView>();
    await render(
      <CustomScroll scrollRef={scrollRef}>
        <Text>Contenido</Text>
      </CustomScroll>,
    );

    expect(scrollRef.current).toBeTruthy();
    expect(typeof scrollRef.current?.scrollTo).toBe('function');
  });
});
