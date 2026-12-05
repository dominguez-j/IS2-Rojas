import {exchangeCodeAsync} from 'expo-auth-session';
import * as Google from 'expo-auth-session/providers/google';
import {useCallback, useMemo} from 'react';

import {getGoogleOAuthClientIds} from '@discordia/config';

import {
  GoogleLoginUnavailableError,
  type GoogleIdTokenProvider,
} from '../model/GoogleLogin';
import {selectGoogleClientId} from './googleClientId';

const clientIds = getGoogleOAuthClientIds();

function useConfiguredGoogleIdToken(): GoogleIdTokenProvider {
  // En native Google devuelve un `code` (PKCE) en vez del id_token. El canje
  // automático del provider solo se expone vía estado, no en el resultado de
  // `promptAsync`, así que se desactiva y se canjea acá.
  const [request, , promptAsync] = Google.useIdTokenAuthRequest({
    ...clientIds,
    shouldAutoExchangeCode: false,
  });

  const requestIdToken = useCallback(async () => {
    const result = await promptAsync();

    if (result.type === 'success') {
      let idToken = result.params.id_token || result.authentication?.idToken;

      if (!idToken && result.params.code && request) {
        const tokens = await exchangeCodeAsync(
          {
            clientId: request.clientId,
            redirectUri: request.redirectUri,
            code: result.params.code,
            extraParams: {code_verifier: request.codeVerifier ?? ''},
          },
          Google.discovery,
        );
        idToken = tokens.idToken;
      }

      if (!idToken) {
        throw new GoogleLoginUnavailableError();
      }

      return idToken;
    }

    if (result.type === 'error') {
      throw new GoogleLoginUnavailableError();
    }

    return null;
  }, [promptAsync, request]);

  return useMemo(
    () => ({isAvailable: true, isReady: request !== null, requestIdToken}),
    [request, requestIdToken],
  );
}

const unconfiguredProvider: GoogleIdTokenProvider = {
  isAvailable: false,
  isReady: false,
  requestIdToken: async () => {
    throw new GoogleLoginUnavailableError();
  },
};

function useUnconfiguredGoogleIdToken(): GoogleIdTokenProvider {
  return unconfiguredProvider;
}

/**
 * La elección es fija en tiempo de build (depende de `EXPO_PUBLIC_*`), así que
 * siempre se ejecuta el mismo hook. Sin client ID, `expo-auth-session` lanza
 * al montar, por eso no se llama.
 */
export const useGoogleIdToken =
  selectGoogleClientId(clientIds) !== undefined
    ? useConfiguredGoogleIdToken
    : useUnconfiguredGoogleIdToken;
