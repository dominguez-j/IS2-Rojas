import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback, useEffect, useState} from 'react';
import {useForm} from 'react-hook-form';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {
  InvalidSetupCodeError,
  TwoFactorConfirmSchema,
  TwoFactorPasswordSchema,
  TwoFactorRequiresPasswordError,
  TwoFactorStateChangedError,
  WrongPasswordError,
  type TwoFactorConfirmModel,
  type TwoFactorPasswordModel,
  type TwoFactorSetup,
  type TwoFactorSettingsRepository,
  type TwoFactorStatus,
} from '../model/TwoFactorModel';

/**
 * `setup`: mostrando el QR y esperando el primer código.
 * `recovery-codes`: el 2FA quedó activo y se muestran los códigos por única vez.
 */
export type TwoFactorSettingsPhase =
  | 'loading'
  | 'load-error'
  | 'disabled'
  | 'setup'
  | 'recovery-codes'
  | 'enabled';

/** Acciones sobre un 2FA activo que se confirman reingresando la contraseña. */
export type TwoFactorPasswordAction = 'disable' | 'regenerate';

const KNOWN_ERRORS = [
  InvalidSetupCodeError,
  TwoFactorRequiresPasswordError,
  TwoFactorStateChangedError,
  WrongPasswordError,
];

export function useTwoFactorSettingsViewModel({
  repository,
}: {
  repository: TwoFactorSettingsRepository;
}) {
  const [phase, setPhase] = useState<TwoFactorSettingsPhase>('loading');
  const [status, setStatus] = useState<TwoFactorStatus | null>(null);
  const [setup, setSetup] = useState<TwoFactorSetup | null>(null);
  const [recoveryCodes, setRecoveryCodes] = useState<string[]>([]);
  const [passwordAction, setPasswordAction] =
    useState<TwoFactorPasswordAction | null>(null);
  const [startingSetup, setStartingSetup] = useState(false);
  const {submitError, setSubmitError} = useSubmitError(error =>
    KNOWN_ERRORS.some(known => error instanceof known)
      ? (error as Error).message
      : null,
  );
  const confirmForm = useForm<TwoFactorConfirmModel>({
    resolver: zodResolver(TwoFactorConfirmSchema),
    mode: 'onTouched',
    defaultValues: {code: ''},
  });
  const passwordForm = useForm<TwoFactorPasswordModel>({
    resolver: zodResolver(TwoFactorPasswordSchema),
    mode: 'onTouched',
    defaultValues: {password: ''},
  });

  // El estado se aplica en el callback de la promesa: un setState sincrónico en
  // el cuerpo del efecto de montaje viola la regla de efectos.
  const fetchStatus = useCallback(
    () =>
      repository.getStatus().then(
        current => {
          setStatus(current);
          setPhase(current.enabled ? 'enabled' : 'disabled');
        },
        () => setPhase('load-error'),
      ),
    [repository],
  );

  useEffect(() => {
    void fetchStatus();
  }, [fetchStatus]);

  const load = useCallback(() => {
    setPhase('loading');
    void fetchStatus();
  }, [fetchStatus]);

  const fail = useCallback(
    (error: unknown) => {
      setSubmitError(error);
      if (error instanceof TwoFactorStateChangedError) {
        load();
      }
    },
    [load, setSubmitError],
  );

  const showRecoveryCodes = useCallback((codes: string[]) => {
    setRecoveryCodes(codes);
    setStatus({enabled: true, remainingRecoveryCodes: codes.length});
    setPhase('recovery-codes');
  }, []);

  const startSetup = useCallback(async () => {
    setSubmitError(null);
    setStartingSetup(true);
    try {
      setSetup(await repository.startSetup());
      setPhase('setup');
    } catch (error) {
      fail(error);
    } finally {
      setStartingSetup(false);
    }
  }, [fail, repository, setSubmitError]);

  const cancelSetup = useCallback(() => {
    setSetup(null);
    confirmForm.reset();
    setPhase('disabled');
  }, [confirmForm]);

  const confirmSetup = confirmForm.handleSubmit(async ({code}) => {
    setSubmitError(null);
    try {
      const codes = await repository.confirmSetup(code);
      setSetup(null);
      confirmForm.reset();
      showRecoveryCodes(codes);
    } catch (error) {
      confirmForm.setValue('code', '');
      fail(error);
    }
  });

  const askPassword = useCallback(
    (action: TwoFactorPasswordAction) => {
      setSubmitError(null);
      passwordForm.reset();
      setPasswordAction(action);
    },
    [passwordForm, setSubmitError],
  );

  const cancelPassword = useCallback(() => {
    setPasswordAction(null);
    passwordForm.reset();
  }, [passwordForm]);

  const submitPassword = passwordForm.handleSubmit(async ({password}) => {
    setSubmitError(null);
    try {
      if (passwordAction === 'disable') {
        await repository.disable(password);
        setStatus({enabled: false, remainingRecoveryCodes: 0});
        setPhase('disabled');
      } else {
        showRecoveryCodes(await repository.regenerateRecoveryCodes(password));
      }
      setPasswordAction(null);
      passwordForm.reset();
    } catch (error) {
      passwordForm.setValue('password', '');
      fail(error);
    }
  });

  const acknowledgeRecoveryCodes = useCallback(() => {
    setRecoveryCodes([]);
    setPhase('enabled');
  }, []);

  return {
    phase,
    status,
    setup,
    recoveryCodes,
    startingSetup,
    passwordAction,
    submitError,
    setSubmitError,
    reload: load,
    startSetup,
    cancelSetup,
    confirmControl: confirmForm.control,
    confirming: confirmForm.formState.isSubmitting,
    confirmSetup,
    askPassword,
    cancelPassword,
    passwordControl: passwordForm.control,
    submittingPassword: passwordForm.formState.isSubmitting,
    submitPassword,
    acknowledgeRecoveryCodes,
  };
}
