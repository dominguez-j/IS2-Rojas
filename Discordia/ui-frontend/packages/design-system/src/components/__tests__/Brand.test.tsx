import {fireEvent, render, screen} from '@testing-library/react-native';

import {Brand} from '../Brand';
import {DiscordiaMascot} from '../DiscordiaMascot';

const hidden = {includeHiddenElements: true} as const;

describe('Brand', () => {
  it('muestra la capibara junto al nombre de la app', async () => {
    await render(<Brand />);

    expect(screen.getByText('discordia')).toBeOnTheScreen();
    expect(screen.getByTestId('brand-mascot', hidden)).toBeOnTheScreen();
  });

  it('la capibara es decorativa: el nombre ya la anuncia', async () => {
    await render(<Brand />);

    const mascot = screen.getByTestId('brand-mascot', hidden);
    expect(mascot.props.accessible).toBe(false);
    expect(mascot.props.importantForAccessibility).toBe('no-hide-descendants');
    expect(screen.queryByRole('image')).toBeNull();
  });
});

describe('Brand tocable', () => {
  it('sin onPress no es un link', async () => {
    await render(<Brand />);

    expect(screen.queryByRole('link')).toBeNull();
  });

  it('con onPress es un link a la bienvenida', async () => {
    const onPress = jest.fn();
    await render(<Brand onPress={onPress} />);

    await fireEvent.press(
      screen.getByRole('link', {name: 'Ir a la bienvenida'}),
    );

    expect(onPress).toHaveBeenCalledTimes(1);
  });
});

describe('DiscordiaMascot', () => {
  it('con descripción se anuncia como imagen', async () => {
    await render(
      <DiscordiaMascot size={120} accessibilityLabel="Capibara de Discordia" />,
    );

    expect(
      screen.getByRole('image', {name: 'Capibara de Discordia'}),
    ).toBeOnTheScreen();
  });
});
