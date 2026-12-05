import {useEffect, useRef} from 'react';
import type {AuthStatus} from '@discordia/auth';

import {useUiSound} from './useUiSound';

/**
 * Suena solo cuando el usuario inicia sesión en este momento, no al abrir la app
 * con una sesión guardada (`loading` → `authenticated`) ni en welcome. Como
 * sigue al clic de "Iniciar sesión", el navegador permite reproducirlo.
 */
export function useSignInSound(status: AuthStatus) {
  const play = useUiSound('signIn');
  const previous = useRef(status);

  useEffect(() => {
    const signedIn =
      previous.current === 'unauthenticated' && status === 'authenticated';
    previous.current = status;
    if (signedIn) play();
  }, [status, play]);
}
