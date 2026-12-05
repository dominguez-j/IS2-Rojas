import {useState} from 'react';

import {useUiSound} from './useUiSound';

export function useAudioControls() {
  const [muted, setMuted] = useState(false);
  const [deafened, setDeafened] = useState(false);
  const playMute = useUiSound('mute');
  const playUnmute = useUiSound('unmute');
  const playDeafen = useUiSound('deafen');
  const playUndeafen = useUiSound('undeafen');

  // El sonido sale del valor actual y no dentro del updater, que React puede
  // ejecutar dos veces en modo estricto.
  const toggleMute = () => {
    if (muted) playUnmute();
    else playMute();
    setMuted(!muted);
  };
  const toggleDeafen = () => {
    const next = !deafened;
    if (next) playDeafen();
    else playUndeafen();
    setDeafened(next);
    if (next) setMuted(true);
  };

  return {muted, deafened, toggleMute, toggleDeafen};
}
