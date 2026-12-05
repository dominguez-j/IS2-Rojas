import {useFocusEffect} from 'expo-router';
import {useCallback, useRef} from 'react';
import {useAuth} from '@discordia/auth';

export type AccountAuthParams = {account?: string; addAccount?: string};

export function useAccountAuthentication({
  account,
  addAccount,
}: AccountAuthParams) {
  const {deviceAccounts, cancelTwoFactor, status} = useAuth();
  const requested = account !== undefined || addAccount !== undefined;
  const expectedUsername = typeof account === 'string' ? account : undefined;
  const reauth =
    !addAccount &&
    deviceAccounts?.accounts.some(row => row.username === expectedUsername);
  const add =
    account === undefined && addAccount === '1' && deviceAccounts !== undefined;
  const managed = Boolean(reauth || add);
  const allowed = requested
    ? managed
    : !deviceAccounts || status !== 'authenticated';
  const focusedRef = useRef(false);
  const handoffRef = useRef(false);

  useFocusEffect(
    useCallback(() => {
      focusedRef.current = true;
      handoffRef.current = false;
      return () => {
        focusedRef.current = false;
        if (managed && !handoffRef.current) cancelTwoFactor();
      };
    }, [cancelTwoFactor, managed]),
  );

  const requireFocus = useCallback(() => {
    if (managed && !focusedRef.current) {
      const error = new Error('Se cerró la autenticación');
      error.name = 'AbortError';
      throw error;
    }
  }, [managed]);

  return {
    allowed,
    managed,
    expectedUsername: reauth ? expectedUsername : undefined,
    params: reauth ? {account: expectedUsername} : add ? {addAccount: '1'} : {},
    requireFocus,
    handoff: () => {
      handoffRef.current = true;
    },
    cancel: cancelTwoFactor,
  };
}
