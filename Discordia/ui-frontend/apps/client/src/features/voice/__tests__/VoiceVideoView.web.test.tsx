/** @jest-environment jsdom */
import {act} from 'react';
import {createRoot, type Root} from 'react-dom/client';
import type {VideoTrack} from 'livekit-client';

import type * as VoiceVideoViewModule from '../view/VoiceVideoView';

// El preset de Jest resuelve la variante .native; acá se prueba la de web.
const {VoiceVideoView} = jest.requireActual<typeof VoiceVideoViewModule>(
  '../view/VoiceVideoView.tsx',
);

function fakeTrack() {
  return {attach: jest.fn(), detach: jest.fn()};
}

let root: Root;
let container: HTMLDivElement;
beforeEach(() => {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
});

async function show(track: ReturnType<typeof fakeTrack>, mirror?: boolean) {
  await act(async () =>
    root.render(
      <VoiceVideoView track={track as unknown as VideoTrack} mirror={mirror} />,
    ),
  );
  return container.querySelector('video')!;
}

describe('VoiceVideoView (web)', () => {
  it('adjunta la pista a un <video> mudo que se reproduce solo', async () => {
    const track = fakeTrack();

    const video = await show(track);

    expect(track.attach).toHaveBeenCalledWith(video);
    expect(video.muted).toBe(true);
    expect(video.autoplay).toBe(true);
  });

  it('suelta la pista al dejar de mostrarse', async () => {
    const track = fakeTrack();
    const video = await show(track);

    await act(async () => root.unmount());

    expect(track.detach).toHaveBeenCalledWith(video);
  });

  it('al cambiar de pista suelta la anterior y adjunta la nueva', async () => {
    const first = fakeTrack();
    const second = fakeTrack();
    const video = await show(first);

    await show(second);

    expect(first.detach).toHaveBeenCalledWith(video);
    expect(second.attach).toHaveBeenCalledWith(video);
  });

  it('espeja solo el video propio', async () => {
    expect((await show(fakeTrack(), true)).style.transform).toBe('scaleX(-1)');
    expect((await show(fakeTrack(), false)).style.transform).toBe('');
  });
});
