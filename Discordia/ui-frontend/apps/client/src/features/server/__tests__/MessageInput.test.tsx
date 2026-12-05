import React, {act} from 'react';
import {DeviceEventEmitter, StyleSheet} from 'react-native';
import {fireEvent, render, screen} from '@testing-library/react-native';

import {MessageInput} from '../view/MessageInput';
import {MAX_MESSAGE_LENGTH} from '../model/MessageDraft';
import {remeasureMessageInput} from '../view/remeasureMessageInput';

jest.mock('../view/remeasureMessageInput', () => ({
  remeasureMessageInput: jest.fn(() => null),
}));

const mockedRemeasure = jest.mocked(remeasureMessageInput);

beforeEach(() => {
  jest.clearAllMocks();
});

const TEST_ID = 'message-input';

// Android mide `compoundPaddingTop + layout.height + compoundPaddingBottom`
// y `layout.height` de una línea supera al lineHeight por las métricas de la
// fuente. Ese extra es el que hacía alternar el input entre los dos estilos.
const FONT_METRICS_OVERSHOOT = 4;

function inputStyle() {
  return StyleSheet.flatten(screen.getByTestId(TEST_ID).props.style);
}

function boxHeight() {
  return inputStyle().height as number;
}

function androidContentSize() {
  const style = inputStyle();
  const padding =
    typeof style.paddingVertical === 'number' ? style.paddingVertical : 0;
  const lineHeight =
    typeof style.lineHeight === 'number' ? style.lineHeight : 20;

  return padding * 2 + lineHeight + FONT_METRICS_OVERSHOOT;
}

function reportAndroidMeasurement() {
  return fireEvent(screen.getByTestId(TEST_ID), 'onContentSizeChange', {
    nativeEvent: {contentSize: {height: androidContentSize()}},
  });
}

describe('MessageInput', () => {
  it('no entra en bucle de medición con el campo vacío', async () => {
    await render(<MessageInput value="" onChangeText={jest.fn()} />);

    const heights: number[] = [];
    for (let i = 0; i < 6; i += 1) {
      await reportAndroidMeasurement();
      heights.push(boxHeight());
    }

    // Si la altura y el estilo dependieran de la medición, cada ciclo cambiaría
    // el padding y el placeholder terminaría temblando.
    expect(new Set(heights).size).toBe(1);
    expect(heights[0]).toBe(36);
    expect(screen.getByTestId(TEST_ID).props.textAlignVertical).toBe('top');
  });

  it('crece con el contenido y vuelve al mínimo al vaciarse', async () => {
    await render(<MessageInput value="" onChangeText={jest.fn()} />);
    await fireEvent(screen.getByTestId('message-input-viewport'), 'layout', {
      nativeEvent: {layout: {width: 240, height: 120, x: 0, y: 0}},
    });
    const input = await screen.findByTestId(TEST_ID);

    await fireEvent(input, 'onContentSizeChange', {
      nativeEvent: {contentSize: {height: 76}},
    });
    expect(boxHeight()).toBe(76);

    // El estado conserva la altura real del contenido: si se acota a MAX ya no
    // se activa el scroll y el texto se corta.
    await fireEvent(input, 'onContentSizeChange', {
      nativeEvent: {contentSize: {height: 240}},
    });
    expect(boxHeight()).toBe(120);
    expect(input.props.scrollEnabled).toBe(true);
    expect(
      screen.getByTestId('message-input-scroll-indicator'),
    ).toBeOnTheScreen();

    await fireEvent(input, 'onChangeText', '');
    expect(boxHeight()).toBe(36);
    expect(input.props.scrollEnabled).toBe(false);
  });

  it('corta el texto al tope del mensaje', async () => {
    const onChangeText = jest.fn();
    await render(<MessageInput value="" onChangeText={onChangeText} />);

    const input = screen.getByTestId(TEST_ID);
    expect(input.props.maxLength).toBe(MAX_MESSAGE_LENGTH);

    await fireEvent(input, 'onChangeText', 'a'.repeat(MAX_MESSAGE_LENGTH + 50));
    expect(onChangeText).toHaveBeenCalledWith('a'.repeat(MAX_MESSAGE_LENGTH));
  });

  it('no supera el tope al insertar un emoji', async () => {
    const onChangeText = jest.fn();
    const value = 'a'.repeat(MAX_MESSAGE_LENGTH);

    await render(<MessageInput value={value} onChangeText={onChangeText} />);
    await fireEvent.press(
      screen.getByRole('button', {name: 'Insertar emoji en el mensaje'}),
    );

    const emojiButton = screen
      .getAllByRole('button')
      .find(node => String(node.props.accessibilityLabel).startsWith('Emoji '));
    expect(emojiButton).toBeDefined();

    await fireEvent.press(emojiButton!);
    expect(onChangeText).toHaveBeenCalledWith(value);
  });

  it('abre el panel de emojis inline como reemplazo del teclado native', async () => {
    await render(<MessageInput value="" onChangeText={jest.fn()} />);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Insertar emoji en el mensaje'}),
    );

    expect(screen.getByTestId('message-emoji-panel')).toBeOnTheScreen();
    expect(screen.queryByTestId('emoji-sheet-backdrop')).toBeNull();
    expect(screen.getAllByTestId('emoji-menu')).toHaveLength(1);
    expect(
      screen
        .getAllByTestId(/message-input-toolbar|message-emoji-panel/)
        .map(node => node.props.testID),
    ).toEqual(['message-input-toolbar', 'message-emoji-panel']);
  });

  it('cierra el panel de emojis al volver a enfocar el campo del mensaje', async () => {
    await render(<MessageInput value="" onChangeText={jest.fn()} />);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Insertar emoji en el mensaje'}),
    );
    expect(screen.getByTestId('message-emoji-panel')).toBeOnTheScreen();

    await fireEvent(screen.getByTestId(TEST_ID), 'focus');

    expect(screen.queryByTestId('message-emoji-panel')).toBeNull();
  });

  it('mantiene el panel abierto al usar su buscador', async () => {
    await render(<MessageInput value="" onChangeText={jest.fn()} />);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Insertar emoji en el mensaje'}),
    );
    await fireEvent(screen.getByTestId('emoji-search-input'), 'focus');

    await act(async () => {
      DeviceEventEmitter.emit('keyboardDidShow', {
        endCoordinates: {height: 300, screenX: 0, screenY: 500, width: 400},
      });
    });

    expect(screen.getByTestId('message-emoji-panel')).toBeOnTheScreen();
  });

  it('muestra cuántos caracteres se escribieron y cuántos quedan', async () => {
    await render(
      <MessageInput value={'a'.repeat(1500)} onChangeText={jest.fn()} />,
    );

    const counter = screen.getByTestId('message-input-counter');
    expect(counter).toHaveTextContent('1500/2000 · quedan 500');
    expect(StyleSheet.flatten(counter.props.style)).toMatchObject({
      position: 'absolute',
      top: 0,
    });
  });

  it('oculta el contador con el campo vacío', async () => {
    await render(<MessageInput value="" onChangeText={jest.fn()} />);

    expect(screen.queryByTestId('message-input-counter')).toBeNull();
  });

  it('achica la caja al borrar aunque el sistema no reporte el encogido', async () => {
    mockedRemeasure.mockReturnValue(60);
    const {rerender} = await render(
      <MessageInput
        value={'línea 1\nlínea 2\nlínea 3'}
        onChangeText={jest.fn()}
      />,
    );
    const input = screen.getByTestId(TEST_ID);

    await fireEvent(input, 'onContentSizeChange', {
      nativeEvent: {contentSize: {height: 76}},
    });
    expect(boxHeight()).toBe(76);

    await rerender(<MessageInput value="línea 1" onChangeText={jest.fn()} />);

    expect(mockedRemeasure).toHaveBeenCalled();
    expect(boxHeight()).toBe(60);
  });

  it('no re-mide al escribir: el crecimiento lo resuelven los eventos', async () => {
    const {rerender} = await render(
      <MessageInput value="hola" onChangeText={jest.fn()} />,
    );

    await rerender(
      <MessageInput value="hola mundo" onChangeText={jest.fn()} />,
    );

    expect(mockedRemeasure).not.toHaveBeenCalled();
  });

  it('vuelve al mínimo cuando el vaciado llega por props (envío)', async () => {
    const {rerender} = await render(
      <MessageInput value={'línea 1\nlínea 2'} onChangeText={jest.fn()} />,
    );

    await fireEvent(screen.getByTestId(TEST_ID), 'onContentSizeChange', {
      nativeEvent: {contentSize: {height: 76}},
    });
    expect(boxHeight()).toBe(76);

    await rerender(<MessageInput value="" onChangeText={jest.fn()} />);

    expect(mockedRemeasure).not.toHaveBeenCalled();
    expect(boxHeight()).toBe(36);
  });

  describe('bloqueado (sin permiso de envío)', () => {
    it('no editable, sin adjuntar ni emojis, placeholder con el motivo', async () => {
      await render(
        <MessageInput
          value=""
          onChangeText={jest.fn()}
          blocked
          blockedPlaceholder="No podés enviar mensajes en este servidor"
        />,
      );

      expect(screen.getByTestId(TEST_ID).props.editable).toBe(false);
      expect(screen.queryByLabelText('Adjuntar archivo')).toBeNull();
      expect(
        screen.queryByLabelText('Insertar emoji en el mensaje'),
      ).toBeNull();
      // El `InputPlaceholder` visible queda oculto para la accesibilidad; el
      // leíble es el placeholder del propio input.
      expect(screen.getByTestId(TEST_ID).props.placeholder).toBe(
        'No podés enviar mensajes en este servidor',
      );
    });

    it('sin bloqueo el placeholder normal convive con adjuntar y emojis', async () => {
      await render(
        <MessageInput
          value=""
          onChangeText={jest.fn()}
          channelName="general"
        />,
      );

      expect(screen.getByTestId(TEST_ID).props.editable).toBe(true);
      expect(screen.getByLabelText('Adjuntar archivo')).toBeOnTheScreen();
      expect(
        screen.getByLabelText('Insertar emoji en el mensaje'),
      ).toBeOnTheScreen();
      expect(screen.getByTestId(TEST_ID).props.placeholder).toBe(
        'Enviar mensaje a #general',
      );
    });
  });
});

describe('MessageInput menciones', () => {
  it('muestra las sugerencias y las inserta al tocar una opción', async () => {
    const onChangeText = jest.fn();
    await render(
      <MessageInput
        value="@ma"
        onChangeText={onChangeText}
        mentionCandidates={[
          {kind: 'user', value: 'mateo', label: 'Mateo Pérez'},
        ]}
      />,
    );
    const input = screen.getByTestId(TEST_ID);

    await fireEvent(input, 'focus');

    expect(screen.getByTestId('mention-suggestions')).toBeOnTheScreen();
    expect(screen.getByText('Mateo Pérez')).toBeOnTheScreen();
    expect(screen.getByText('@mateo')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('mention-option-user-mateo'));

    expect(onChangeText).toHaveBeenCalledWith('@mateo ');
  });

  it('no muestra sugerencias si no hay candidatos o el token terminó con espacio', async () => {
    await render(<MessageInput value="@ma" onChangeText={jest.fn()} />);
    await fireEvent(screen.getByTestId(TEST_ID), 'focus');
    expect(screen.queryByTestId('mention-suggestions')).not.toBeOnTheScreen();

    await render(
      <MessageInput
        value="@mateo "
        onChangeText={jest.fn()}
        mentionCandidates={[{kind: 'user', value: 'mateo', label: 'Mateo'}]}
      />,
    );
    await fireEvent(screen.getByTestId(TEST_ID), 'focus');
    expect(screen.queryByTestId('mention-suggestions')).not.toBeOnTheScreen();
  });
});
