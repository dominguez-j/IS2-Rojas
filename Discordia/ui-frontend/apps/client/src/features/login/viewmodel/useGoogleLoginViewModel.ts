import {useCallback, useMemo, useState} from 'react';
import {DeviceAccountError} from '@discordia/contracts';

import {
  GoogleLoginRejectedError,
  GoogleLoginUnavailableError,
  type GoogleIdTokenProvider,
  type GoogleLoginRepository,
} from '../model/GoogleLogin';

export function useGoogleLoginViewModel(
  provider: GoogleIdTokenProvider,
  repository: GoogleLoginRepository,
  onLoggedIn?: () => void,
) {
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const signIn = useCallback(async () => {
    setError(null);
    setIsSubmitting(true);

    try {
      const idToken = await provider.requestIdToken();

      if (!idToken) {
        setIsSubmitting(false);
        return;
      }

      await repository.loginWithGoogle(idToken);
      setIsSubmitting(false);
      onLoggedIn?.();
    } catch (caught) {
      setIsSubmitting(false);

      if (caught instanceof Error && caught.name === 'AbortError') return;
      if (
        caught instanceof DeviceAccountError ||
        caught instanceof GoogleLoginUnavailableError ||
        caught instanceof GoogleLoginRejectedError
      ) {
        setError(caught.message);
        return;
      }

      setError('No se pudo iniciar sesión con Google. Intentá nuevamente.');
    }
  }, [onLoggedIn, provider, repository]);

  const clearError = useCallback(() => setError(null), []);

  return useMemo(
    () => ({
      isVisible: provider.isAvailable,
      isDisabled: !provider.isReady || isSubmitting,
      isSubmitting,
      error,
      signIn,
      clearError,
    }),
    [
      clearError,
      error,
      isSubmitting,
      provider.isAvailable,
      provider.isReady,
      signIn,
    ],
  );
}
