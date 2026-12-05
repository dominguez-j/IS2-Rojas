import React from 'react';
import {render} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {Icon} from '../Icon';

describe('Icon (native)', () => {
  it('renderiza con la fuente nativa y sin elementos DOM', async () => {
    const {toJSON} = await render(<Icon name="home" color="#ffffff" />);
    const tree = toJSON();

    if (!tree) throw new Error('Icon no renderizó nada');

    // @iconify/react renderiza <span>/<svg>, que React Native no sabe dibujar.
    expect(tree.type).toBe('Text');
    expect(StyleSheet.flatten(tree.props.style)).toEqual(
      expect.objectContaining({fontFamily: 'material'}),
    );
    expect(tree.children?.[0]).not.toBe('');
  });
});
