import {render, screen} from '@testing-library/react-native';
import {Dimensions} from 'react-native';

import {emojiToken} from '../model/ServerEmojiModel';
import type {ServerEmoji} from '../model/ServerEmojiModel';
import {MessageText} from '../view/MessageText';

const PARTY: ServerEmoji = {
  id: '0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b',
  name: 'party',
  imageUrl: 'https://cdn/party.png',
  available: false,
  status: 'AVAILABLE',
  rejectionReason: null,
};

// El tamaño acompaña el tamaño de letra del sistema.
const scaled = (size: number) => {
  const scaledSize = size * Dimensions.get('window').fontScale;
  return {width: scaledSize, height: scaledSize};
};

describe('MessageText', () => {
  it('muestra el emoji como imagen aunque haya sido eliminado', async () => {
    await render(
      <MessageText text={`hola ${emojiToken(PARTY)}`} emojis={[PARTY]} />,
    );

    expect(screen.getByLabelText(':party:')).toBeOnTheScreen();
  });

  it('agranda los emojis cuando el mensaje es solo emojis', async () => {
    const token = emojiToken(PARTY);
    await render(<MessageText text={`${token} ${token}`} emojis={[PARTY]} />);
    expect(screen.getAllByLabelText(':party:')[0]).toHaveStyle(scaled(48));
  });

  it('mantiene el tamaño en línea cuando el emoji va con texto', async () => {
    await render(
      <MessageText text={`hola ${emojiToken(PARTY)}`} emojis={[PARTY]} />,
    );
    expect(screen.getByLabelText(':party:')).toHaveStyle(scaled(28));
  });

  it('cae en :nombre: cuando el emoji no está en el catálogo', async () => {
    await render(
      <MessageText text={`hola ${emojiToken(PARTY)}`} emojis={[]} />,
    );

    expect(screen.getByText('hola :party:')).toBeOnTheScreen();
  });
});

describe('MessageText menciones', () => {
  it('resalta solo las menciones resueltas por el backend', async () => {
    await render(
      <MessageText
        text="hola @mateo y @nadie"
        emojis={[]}
        mentions={[{kind: 'user', target: 'mateo'}]}
      />,
    );

    expect(screen.getByText('@mateo')).toBeOnTheScreen();
    expect(screen.getByText(/y @nadie/)).toBeOnTheScreen();
  });

  it('muestra el alias visible sin cambiar el username del token', async () => {
    await render(
      <MessageText
        text="hola @mateo"
        emojis={[]}
        mentions={[{kind: 'user', target: 'mateo'}]}
        mentionAliases={{mateo: 'Mateo Pérez'}}
      />,
    );

    expect(screen.getByText('@Mateo Pérez')).toBeOnTheScreen();
    expect(screen.queryByText('@mateo')).not.toBeOnTheScreen();
  });

  it('cae al username cuando no hay alias cargado', async () => {
    await render(
      <MessageText
        text="hola @mateo"
        emojis={[]}
        mentions={[{kind: 'user', target: 'mateo'}]}
      />,
    );

    expect(screen.getByText('@mateo')).toBeOnTheScreen();
  });

  it('usa el estilo de automención cuando la resolución la marca como propia', async () => {
    await render(
      <MessageText
        text="hola @lucia"
        emojis={[]}
        mentions={[{kind: 'user', target: 'lucia', self: true}]}
      />,
    );

    expect(screen.getByText('@lucia')).toHaveStyle({fontWeight: '600'});
  });
});
