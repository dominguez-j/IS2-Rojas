import {fireEvent, render, screen} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {useIsCompactLayout} from '../../../shared/layout/useIsCompactLayout';
import {WelcomeScreen} from '../view/WelcomeScreen';

jest.mock('../../../shared/layout/useIsCompactLayout', () => ({
  useIsCompactLayout: jest.fn(() => false),
}));

async function renderWelcome() {
  const onLoginPress = jest.fn();
  const onRegisterPress = jest.fn();
  const onOpenLink = jest.fn();
  await render(
    <WelcomeScreen
      onLoginPress={onLoginPress}
      onRegisterPress={onRegisterPress}
      onOpenLink={onOpenLink}
    />,
  );
  return {onLoginPress, onRegisterPress, onOpenLink};
}

async function openDesktopTeam() {
  await fireEvent.press(screen.getByTestId('welcome-team-toggle'));
}

describe('WelcomeScreen', () => {
  beforeEach(() => {
    jest.mocked(useIsCompactLayout).mockReturnValue(false);
  });

  it('usa la marca del design system con la capibara', async () => {
    await renderWelcome();

    expect(screen.getByText('discordia')).toBeOnTheScreen();
    expect(
      screen.getByRole('image', {
        name: 'Capibara de Discordia con un globo de chat',
      }),
    ).toBeOnTheScreen();
  });

  it('inicia sesión o crea una cuenta', async () => {
    const {onLoginPress, onRegisterPress} = await renderWelcome();

    await fireEvent.press(screen.getByTestId('welcome-login'));
    await fireEvent.press(screen.getByTestId('welcome-register'));

    expect(onLoginPress).toHaveBeenCalledTimes(1);
    expect(onRegisterPress).toHaveBeenCalledTimes(1);
  });

  it('separa la portada del equipo y permite volver', async () => {
    await renderWelcome();

    expect(screen.getByText('TU ESPACIO PARA CONECTAR')).toBeOnTheScreen();
    expect(screen.queryByText('Conversá')).toBeNull();
    expect(screen.queryByTestId('welcome-team-section')).toBeNull();
    await openDesktopTeam();
    expect(screen.queryByTestId('welcome-desktop-page')).toBeNull();
    expect(screen.getByTestId('welcome-team-section')).toBeOnTheScreen();
    for (const member of [
      'Mateo Serrano',
      'Jonathan Dominguez',
      'Federico Zanor',
      'Joaquín Schapira',
      'Victor Oliva',
      'Santiago Rocco',
    ]) {
      expect(screen.getByText(member)).toBeOnTheScreen();
    }
    await fireEvent.press(screen.getByTestId('welcome-desktop-home'));
    expect(screen.getByTestId('welcome-desktop-page')).toBeOnTheScreen();
    expect(screen.queryByTestId('welcome-team-section')).toBeNull();
    await fireEvent.press(screen.getByTestId('welcome-team-footer'));
    expect(screen.getByTestId('welcome-team-section')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('welcome-desktop-team-back'));
    expect(screen.getByTestId('welcome-desktop-page')).toBeOnTheScreen();
  });

  it('muestra las fotos de los seis integrantes en escritorio', async () => {
    await renderWelcome();
    await openDesktopTeam();

    for (const id of [
      'mateo',
      'jonathan',
      'federico',
      'joaquin',
      'victor',
      'santiago',
    ]) {
      expect(
        screen.getByTestId(`welcome-avatar-${id}-image`),
      ).toBeOnTheScreen();
    }
  });

  it('muestra el correo de cada integrante para copiarlo', async () => {
    await renderWelcome();
    await openDesktopTeam();

    for (const [id, email] of [
      ['mateo', 'mvserrano@fi.uba.ar'],
      ['jonathan', 'jgdominguez@fi.uba.ar'],
      ['victor', 'voliva@fi.uba.ar'],
      ['federico', 'fzanor@fi.uba.ar'],
      ['joaquin', 'jschapira@fi.uba.ar'],
      ['santiago', 'srocco@fi.uba.ar'],
    ] as const) {
      expect(screen.getByTestId(`welcome-member-${id}`)).toHaveTextContent(
        new RegExp(email),
      );
      expect(screen.getByText(email).props.selectable).toBe(true);
    }
  });

  it('el logo de GitHub de cada tarjeta abre su perfil', async () => {
    const {onOpenLink} = await renderWelcome();
    await openDesktopTeam();

    for (const [name, url] of [
      ['Mateo Serrano', 'https://github.com/Mateo-Serrano-2004'],
      ['Jonathan Dominguez', 'https://github.com/dominguez-j'],
      ['Federico Zanor', 'https://github.com/fedeza01'],
      ['Joaquín Schapira', 'https://github.com/joaquinschapira'],
      ['Victor Oliva', 'https://github.com/VictorAOM'],
      ['Santiago Rocco', 'https://github.com/SantiagoRocco'],
    ] as const) {
      await fireEvent.press(
        screen.getByRole('link', {name: `GitHub de ${name}`}),
      );
      expect(onOpenLink).toHaveBeenLastCalledWith(url);
    }
    expect(onOpenLink).toHaveBeenCalledTimes(6);
  });

  it('en escritorio el logo de GitHub va debajo del nombre, sin posición absoluta', async () => {
    await renderWelcome();
    await openDesktopTeam();

    const logo = screen.getByTestId('welcome-github-victor');
    expect(StyleSheet.flatten(logo.props.style)).toEqual(
      expect.objectContaining({flexDirection: 'row', alignItems: 'center'}),
    );
  });

  it('el corrector no tiene link a GitHub', async () => {
    await renderWelcome();
    await openDesktopTeam();

    expect(screen.getAllByRole('link')).toHaveLength(6);
    expect(screen.queryByRole('link', {name: /Jose/})).toBeNull();
  });

  it('presenta al corrector aparte del equipo', async () => {
    await renderWelcome();
    await openDesktopTeam();

    expect(screen.getByText('ACOMPAÑAMIENTO ACADÉMICO')).toBeOnTheScreen();
    const corrector = screen.getByTestId('welcome-corrector');
    expect(corrector).toHaveTextContent(/Jose Slavkis/);
    expect(corrector).toHaveTextContent(/Nuestro corrector/);
    expect(screen.getByTestId('welcome-avatar-jose-image')).toBeOnTheScreen();
    expect(screen.queryByTestId('welcome-member-jose')).toBeNull();
  });

  it('el scroll ocupa la pantalla para poder llegar hasta el corrector', async () => {
    await renderWelcome();

    // `CustomScroll` envuelve el ScrollView en una vista que toma el `style`.
    const wrapper = screen.getByTestId('welcome-scroll').parent;
    expect(StyleSheet.flatten(wrapper?.props.style)).toEqual(
      expect.objectContaining({flex: 1}),
    );
  });

  it('en escritorio el equipo entra en dos filas de tres', async () => {
    await renderWelcome();
    await openDesktopTeam();

    const grid = screen.getByTestId('welcome-member-mateo').parent;
    const card = StyleSheet.flatten(
      screen.getByTestId('welcome-member-mateo').props.style,
    );
    expect(StyleSheet.flatten(grid?.props.style)).toEqual(
      expect.objectContaining({flexDirection: 'row', flexWrap: 'wrap'}),
    );
    expect(card.width).toBe('31%');
    expect(card.backgroundColor).toBeUndefined();
    expect(card.borderWidth).toBeUndefined();
  });

  it('en compacto abre el equipo en dos columnas y permite volver', async () => {
    jest.mocked(useIsCompactLayout).mockReturnValue(true);
    const {onOpenLink} = await renderWelcome();
    expect(screen.queryByTestId('welcome-member-victor')).toBeNull();
    expect(screen.getByText('¡Bienvenido a Discordia!')).toBeOnTheScreen();
    expect(screen.queryByText('Conversá')).toBeNull();
    await fireEvent.press(screen.getByTestId('welcome-team-footer'));
    expect(
      screen.getByTestId('welcome-avatar-federico-image'),
    ).toBeOnTheScreen();
    expect(
      screen.getByTestId('welcome-avatar-santiago-image'),
    ).toBeOnTheScreen();
    const card = StyleSheet.flatten(
      screen.getByTestId('welcome-member-victor').props.style,
    );
    expect(card).toEqual(
      expect.objectContaining({width: '48%', flexDirection: 'column'}),
    );
    expect(screen.getByTestId('welcome-corrector')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('welcome-github-victor'));
    expect(onOpenLink).toHaveBeenCalledWith('https://github.com/VictorAOM');
    await fireEvent.press(screen.getByText('Volver al inicio'));
    expect(screen.getByTestId('welcome-login')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('welcome-team-footer'));
    expect(screen.getByTestId('welcome-member-victor')).toBeOnTheScreen();
  });

  it('en compacto el capibara del encabezado del equipo vuelve al inicio', async () => {
    jest.mocked(useIsCompactLayout).mockReturnValue(true);
    await renderWelcome();
    await fireEvent.press(screen.getByTestId('welcome-team-footer'));
    expect(screen.getByTestId('welcome-member-victor')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('welcome-team-brand'));

    expect(screen.queryByTestId('welcome-member-victor')).toBeNull();
    expect(screen.getByTestId('welcome-login')).toBeOnTheScreen();
  });

  it('en escritorio apila los botones de la portada', async () => {
    await renderWelcome();

    const actions = screen.getByTestId('welcome-actions');
    expect(StyleSheet.flatten(actions.props.style).flexDirection).toBe(
      'column',
    );
  });

  it('en compacto apila el hero y los botones con el corte del resto de la app', async () => {
    jest.mocked(useIsCompactLayout).mockReturnValue(true);
    await renderWelcome();

    const actions = screen.getByTestId('welcome-actions');
    expect(StyleSheet.flatten(actions.props.style).flexDirection).toBe(
      'column',
    );
  });

  it.each([true, false])(
    'ajusta el alto mínimo al viewport (compacto: %s)',
    async compact => {
      jest.mocked(useIsCompactLayout).mockReturnValue(compact);
      await renderWelcome();
      const page = () =>
        screen.getByTestId(
          compact ? 'welcome-mobile-page' : 'welcome-desktop-page',
        );
      for (const height of [900, 450]) {
        await fireEvent(screen.getByTestId('welcome-scroll'), 'layout', {
          nativeEvent: {layout: {x: 0, y: 0, width: 390, height}},
        });
        const style = StyleSheet.flatten(page().props.style);
        expect(style.minHeight).toBe(height);
        expect(style.height).toBeUndefined();
        expect(style.flexShrink).toBe(0);
      }
    },
  );
});
