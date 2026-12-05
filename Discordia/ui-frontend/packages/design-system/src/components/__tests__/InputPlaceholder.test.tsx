import React from 'react';
import {render, screen} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {InputPlaceholder} from '../InputPlaceholder';

// El placeholder se oculta del árbol de accesibilidad (lo anuncia el input
// nativo), así que las queries tienen que incluir elementos ocultos.
const visible = {includeHiddenElements: true} as const;

describe('InputPlaceholder', () => {
  it('renderiza una sola línea y corta con elipsis al final', async () => {
    await render(<InputPlaceholder text="Enviar mensaje a #anuncios" />);

    const placeholder = screen.getByText('Enviar mensaje a #anuncios', visible);
    expect(placeholder.props.numberOfLines).toBe(1);
    expect(placeholder.props.ellipsizeMode).toBe('tail');
  });

  it('no lo lee el lector de pantalla ni intercepta los toques', async () => {
    await render(<InputPlaceholder text="Buscar conversación" />);

    const placeholder = screen.getByText('Buscar conversación', visible);
    expect(StyleSheet.flatten(placeholder.props.style).pointerEvents).toBe(
      'none',
    );
    expect(placeholder.props.accessibilityElementsHidden).toBe(true);
    expect(placeholder.props.importantForAccessibility).toBe(
      'no-hide-descendants',
    );
  });

  it('usa el color de placeholder y respeta las métricas del input', async () => {
    await render(
      <InputPlaceholder
        text="Buscar"
        style={{left: 8, top: 6, fontSize: 13}}
      />,
    );

    const style = StyleSheet.flatten(
      screen.getByText('Buscar', visible).props.style,
    );
    expect(style).toEqual(
      expect.objectContaining({
        position: 'absolute',
        left: 8,
        top: 6,
        fontSize: 13,
      }),
    );
    expect(typeof style.color).toBe('string');
  });
});
