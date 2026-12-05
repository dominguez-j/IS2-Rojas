import {useEffect} from 'react';

import {SecondaryButton, colors, useToast} from '@discordia/design-system';

import type {
  GoogleIdTokenProvider,
  GoogleLoginRepository,
} from '../model/GoogleLogin';
import {useGoogleLoginViewModel} from '../viewmodel/useGoogleLoginViewModel';
import {GoogleLogo} from './GoogleLogo';

export type GoogleLoginDependencies = {
  provider: GoogleIdTokenProvider;
  repository: GoogleLoginRepository;
};

export function GoogleLoginSection({
  provider,
  repository,
  onLoggedIn,
}: GoogleLoginDependencies & {onLoggedIn?: () => void}) {
  const {isVisible, isDisabled, isSubmitting, error, signIn, clearError} =
    useGoogleLoginViewModel(provider, repository, onLoggedIn);
  const {showToast} = useToast();

  useEffect(() => {
    if (error) {
      showToast({
        message: error,
        testID: 'login-google-error',
        onDismiss: clearError,
      });
    }
  }, [clearError, error, showToast]);

  if (!isVisible) {
    return null;
  }

  return (
    <SecondaryButton
      title={isSubmitting ? 'Conectando con Google…' : 'Continuar con Google'}
      onPress={signIn}
      disabled={isDisabled}
      icon={<GoogleLogo />}
      textColor={colors.textPrimary}
    />
  );
}
