/**
 * @jest-environment jsdom
 */
import type * as VoiceAudioSession from '../data/voiceAudioSession';

jest.mock('livekit-client', () => ({
  Track: {Kind: {Audio: 'audio', Video: 'video'}},
}));

// El preset de Jest resuelve la variante .native; acá se prueba la de web.
const {playRemoteAudio, stopRemoteAudio} = jest.requireActual<
  typeof VoiceAudioSession
>('../data/voiceAudioSession.ts');

function fakeTrack(kind: string) {
  const elements: HTMLMediaElement[] = [];
  return {
    kind,
    attach: jest.fn(() => {
      const element = document.createElement('audio');
      elements.push(element);
      return element;
    }),
    detach: jest.fn(() => elements.splice(0)),
  };
}

type Track = Parameters<typeof playRemoteAudio>[0];

describe('voiceAudioSession (web)', () => {
  afterEach(() => {
    document.body.innerHTML = '';
  });

  it('agrega un <audio> a la página por cada pista de audio', () => {
    playRemoteAudio(fakeTrack('audio') as unknown as Track);

    expect(document.querySelectorAll('audio')).toHaveLength(1);
  });

  it('no adjunta pistas que no son de audio', () => {
    const track = fakeTrack('video');

    playRemoteAudio(track as unknown as Track);

    expect(track.attach).not.toHaveBeenCalled();
  });

  it('saca de la página los <audio> de la pista al soltarla', () => {
    const track = fakeTrack('audio') as unknown as Track;
    playRemoteAudio(track);

    stopRemoteAudio(track);

    expect(document.querySelectorAll('audio')).toHaveLength(0);
  });
});
