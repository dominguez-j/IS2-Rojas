import {SafeAreaProvider} from 'react-native-safe-area-context';
import {
  Stack,
  useGlobalSearchParams,
  usePathname,
  useRouter,
} from 'expo-router';
import Head from 'expo-router/head';
import {StatusBar} from 'expo-status-bar';
import * as WebBrowser from 'expo-web-browser';
import * as Notifications from 'expo-notifications';
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
  StyleSheet,
  View,
} from 'react-native';
import {GestureHandlerRootView} from 'react-native-gesture-handler';
import {useCallback, useEffect, useMemo} from 'react';

import {AuthProvider, useAuth} from '@discordia/auth';
import {
  isAccountPushEnabled,
  isAccountPushSimulationEnabled,
} from '@discordia/config';
import {HttpAccountPushRepository} from '../features/push/data/HttpAccountPushRepository';
import {MockAccountPushService} from '../features/push/data/MockAccountPushService';
import {colors, ToastProvider} from '@discordia/design-system';
import {HttpBlockRepository} from '../features/blocks/data/HttpBlockRepository';
import {HttpPublicProfileRepository} from '../features/profile/data/HttpPublicProfileRepository';
import {HttpUserProfileRepository} from '../features/profile/data/HttpUserProfileRepository';
import {
  thumbnailRefreshRegistration,
  thumbnailReconcileRegistration,
  type ThumbnailRefreshContext,
} from '../features/profile/model/ThumbnailRefreshCommand';
import {profileCache} from '../shared/cache/defaultProfileCache';
import {publicProfileCache} from '../shared/cache/defaultPublicProfileCache';
import {BlocksProvider} from '../shared/blocks/BlocksProvider';
import {ProfileProvider} from '../shared/profile/ProfileProvider';
import {RealtimeProvider} from '../shared/realtime/RealtimeProvider';
import {ReactiveMessagingSocket} from '../shared/realtime/data/ReactiveMessagingSocket';
import {FrameHandlerRegistry} from '../shared/realtime/application/FrameHandlerRegistry';
import {RealtimeCommandFactory} from '../shared/realtime/application/RealtimeCommandFactory';
import {RealtimeCommandExecutor} from '../shared/realtime/application/RealtimeCommandExecutor';
import {RealtimeCommandPipeline} from '../shared/realtime/application/RealtimeCommandPipeline';
import {systemRealtimeScheduler} from '../shared/realtime/data/systemRealtimeScheduler';
import type {RealtimeEventSource} from '../shared/realtime/model/RealtimeEventSource';

import {usePushRegistration} from '../features/push/viewmodel/usePushRegistration';
import {
  useAccountPushRegistration,
  type AccountPushRepositoryFactory,
} from '../features/push/viewmodel/useAccountPushRegistration';
import {AccountPushSettingsContext} from '../features/push/view/AccountPushSettings';
import {PushPermissionPrompt} from '../features/push/view/PushPermissionPrompt';
import {useSignInSound} from '../shared/hooks/useSignInSound';
import {
  INCOMING_CALL_CATEGORY,
  JOIN_INCOMING_CALL,
  REJECT_INCOMING_CALL,
  readIncomingCallPush,
} from '../features/voice/model/IncomingCallPush';
import {
  IncomingCallPushContext,
  useIncomingCallPushQueue,
} from '../features/voice/viewmodel/incomingCallPushContext';

import '../global.css';

// En web, Google vuelve a la raíz del sitio dentro del popup de login. Esto le
// pasa el resultado a la ventana original y cierra el popup. Va en el layout
// raíz porque en producción las rutas se cargan al renderizarse: si viviera en
// la ruta de login, el popup (que cae en `/`) nunca lo ejecutaría.
WebBrowser.maybeCompleteAuthSession();

const mockAccountPush = new MockAccountPushService();
const httpAccountPush: AccountPushRepositoryFactory = api =>
  new HttpAccountPushRepository(api);
const simulatedAccountPush: AccountPushRepositoryFactory = (_api, username) =>
  mockAccountPush.forAccount(username);

function RootNavigator() {
  const pushRegistration = usePushRegistration();
  const realPush = isAccountPushEnabled();
  const simulatePush = !realPush && __DEV__ && isAccountPushSimulationEnabled();
  const accountPush = useAccountPushRegistration(
    realPush ? httpAccountPush : simulatePush ? simulatedAccountPush : null,
    simulatePush,
  );
  const pushSettings =
    accountPush ??
    (pushRegistration.status !== 'unsupported'
      ? {
          busy: pushRegistration.status === 'registering',
          ...pushRegistration.pauseSettings,
          registration: pushRegistration,
          simulated: false,
        }
      : null);
  const {status, sessionExpired, deviceAccounts} = useAuth();
  const usesAccountSwitcher = deviceAccounts !== undefined;
  const router = useRouter();
  const pathname = usePathname();
  const {value: incomingCalls, enqueue: enqueueIncomingCall} =
    useIncomingCallPushQueue();
  const {
    callPushId,
    callPushRecipient,
    callPushEnvironment,
    callPushExpiresAt,
  } = useGlobalSearchParams();

  useEffect(() => {
    if (typeof callPushId !== 'string') return;
    const intent = readIncomingCallPush({
      scope: 'call',
      callId: callPushId,
      recipientUsername: callPushRecipient,
      environment: callPushEnvironment,
      expiresAt: callPushExpiresAt,
    });
    if (intent) enqueueIncomingCall(intent);
    if (status === 'authenticated' && pathname === '/home') {
      router.setParams({
        callPushId: undefined,
        callPushRecipient: undefined,
        callPushEnvironment: undefined,
        callPushExpiresAt: undefined,
      });
    }
  }, [
    callPushId,
    callPushRecipient,
    callPushEnvironment,
    callPushExpiresAt,
    enqueueIncomingCall,
    pathname,
    router,
    status,
  ]);

  useEffect(() => {
    if (
      Platform.OS !== 'web' ||
      typeof navigator === 'undefined' ||
      !navigator.serviceWorker
    )
      return;
    const listener = (event: MessageEvent) => {
      if (event.origin && event.origin !== window.location.origin) return;
      if (event.data?.type !== 'discordia:incoming-call') return;
      const intent = readIncomingCallPush(event.data.data, event.data.action);
      if (intent) {
        enqueueIncomingCall(intent);
        if (pathname !== '/home' && status === 'authenticated')
          router.navigate('/home');
      }
    };
    navigator.serviceWorker.addEventListener('message', listener);
    return () =>
      navigator.serviceWorker.removeEventListener('message', listener);
  }, [enqueueIncomingCall, pathname, router, status]);

  useEffect(() => {
    if (
      Platform.OS !== 'web' &&
      status === 'authenticated' &&
      incomingCalls.pending
    )
      router.navigate('/home');
  }, [incomingCalls.pending, router, status]);

  useEffect(() => {
    if (Platform.OS === 'web') return;

    void Notifications.setNotificationCategoryAsync(INCOMING_CALL_CATEGORY, [
      {
        identifier: JOIN_INCOMING_CALL,
        buttonTitle: 'Unirse',
        options: {opensAppToForeground: true},
      },
      {
        identifier: REJECT_INCOMING_CALL,
        buttonTitle: 'Rechazar',
        options: {opensAppToForeground: true, isDestructive: true},
      },
    ]).catch(() => {
      console.warn('No se pudo registrar la categoría de push de llamadas');
    });
    let active = true;

    const openNotificationTarget = (
      response: Notifications.NotificationResponse,
    ) => {
      if (!active) return;
      const value = response.notification.request.content.data;
      if (!value || typeof value !== 'object') return;
      const data = value as Record<string, unknown>;
      if (data.scope === 'call') {
        const intent = readIncomingCallPush(data, response.actionIdentifier);
        if (intent) enqueueIncomingCall(intent);
        void Notifications.clearLastNotificationResponseAsync().catch(
          () => undefined,
        );
        return;
      }
      if (data.scope === 'dm' && typeof data.conversationId === 'string') {
        void router.push({
          pathname: '/home',
          params: {conversationId: data.conversationId},
        });
      } else if (
        data.scope === 'channel' &&
        typeof data.serverId === 'string' &&
        typeof data.channelId === 'string'
      ) {
        void router.push({
          pathname: '/home',
          params: {serverId: data.serverId, channelId: data.channelId},
        });
      }
    };

    void Notifications.getLastNotificationResponseAsync()
      .then(response => {
        if (response) openNotificationTarget(response);
      })
      .catch(() => undefined);
    const subscription = Notifications.addNotificationResponseReceivedListener(
      openNotificationTarget,
    );
    return () => {
      active = false;
      subscription.remove();
    };
  }, [enqueueIncomingCall, router]);

  // Cuando la sesión caduca a mitad de uso, el guard del Stack redirige al
  // primer destino público (welcome); sesión caducada debe caer en login.
  useEffect(() => {
    if (status === 'unauthenticated' && sessionExpired) {
      void router.replace(
        usesAccountSwitcher && deviceAccounts?.availability !== 'unavailable'
          ? '/accounts'
          : '/login',
      );
    }
  }, [
    status,
    sessionExpired,
    usesAccountSwitcher,
    deviceAccounts?.availability,
    router,
  ]);

  if (status === 'loading') {
    return (
      <View style={styles.loading}>
        <ActivityIndicator accessibilityLabel="Cargando" />
      </View>
    );
  }

  // Una caída del Gateway no debe bloquear las rutas públicas.
  // El selector de cuentas y las operaciones de autenticación manejan sus errores.

  const isAuthenticated = status === 'authenticated';

  return (
    <IncomingCallPushContext.Provider value={incomingCalls}>
      <AccountPushSettingsContext.Provider value={pushSettings}>
        <Stack screenOptions={{headerShown: false}}>
          <Stack.Protected guard={isAuthenticated}>
            <Stack.Screen name="home" />
            <Stack.Screen
              name="create-server"
              options={{
                presentation: 'transparentModal',
                animation: 'fade',
                contentStyle: {backgroundColor: 'transparent'},
              }}
            />
            <Stack.Screen
              name="create-channel"
              options={{
                presentation: 'transparentModal',
                animation: 'fade',
                contentStyle: {backgroundColor: 'transparent'},
              }}
            />
            <Stack.Screen name="setup-pin" />
            <Stack.Screen name="two-factor-settings" />
            <Stack.Screen name="points" />
            <Stack.Screen name="blocked-users" />
            <Stack.Screen name="roles" />
            <Stack.Screen name="server-settings" />
            <Stack.Screen name="channel-settings" />
            <Stack.Screen
              name="create-category"
              options={{
                presentation: 'transparentModal',
                animation: 'fade',
                contentStyle: {backgroundColor: 'transparent'},
              }}
            />
            <Stack.Screen
              name="invite-server"
              options={{
                presentation: 'transparentModal',
                animation: 'fade',
                contentStyle: {backgroundColor: 'transparent'},
              }}
            />
          </Stack.Protected>
          <Stack.Protected guard={!isAuthenticated}>
            <Stack.Screen name="welcome" />
          </Stack.Protected>
          <Stack.Protected guard={usesAccountSwitcher}>
            <Stack.Screen
              name="accounts"
              options={{presentation: 'transparentModal', animation: 'fade'}}
            />
          </Stack.Protected>
          <Stack.Protected guard={!isAuthenticated || usesAccountSwitcher}>
            <Stack.Screen name="login" />
            <Stack.Screen name="pin-login" />
            <Stack.Screen name="two-factor" />
          </Stack.Protected>
          <Stack.Protected guard={!isAuthenticated}>
            <Stack.Screen name="register" />
            <Stack.Screen name="forgot-password" />
            <Stack.Screen name="recover-password" />
          </Stack.Protected>
          {/* Pública: el link de invitación tiene que abrir aunque no haya sesión. */}
          <Stack.Screen name="invite/[token]" />
          {/* Pública: vuelta del checkout de Mercado Pago que reabre la app mobile. */}
          <Stack.Screen name="checkout-return" />
        </Stack>
        {Platform.OS === 'web' ||
        (Platform.OS === 'android' &&
          isAuthenticated &&
          pathname === '/home' &&
          !accountPush?.busy) ? (
          <PushPermissionPrompt
            registration={accountPush?.registration ?? pushRegistration}
            simulated={accountPush?.simulated}
            device={Platform.OS === 'android'}
          />
        ) : null}
      </AccountPushSettingsContext.Provider>
    </IncomingCallPushContext.Provider>
  );
}

function SignInSound() {
  const {status} = useAuth();
  useSignInSound(status);
  return null;
}

export default function RootLayout() {
  const keyboardBehavior =
    Platform.OS === 'ios'
      ? 'padding'
      : Platform.OS === 'android'
        ? 'height'
        : undefined;

  return (
    <GestureHandlerRootView style={styles.gestureRoot}>
      <Head>
        <title>Discordia</title>
      </Head>
      <SafeAreaProvider>
        <AuthProvider>
          <AuthenticatedProfileProvider>
            <StatusBar style="light" />
            <ToastProvider>
              <View style={styles.root}>
                <KeyboardAvoidingView
                  style={styles.keyboard}
                  behavior={keyboardBehavior}>
                  <SignInSound />
                  <RootNavigator />
                </KeyboardAvoidingView>
              </View>
            </ToastProvider>
          </AuthenticatedProfileProvider>
        </AuthProvider>
      </SafeAreaProvider>
    </GestureHandlerRootView>
  );
}

function AuthenticatedProfileProvider({children}: {children: React.ReactNode}) {
  const {apiClient, username, status, deviceSessionRevision} = useAuth();
  const createRuntime = useCallback(
    () =>
      new ReactiveMessagingSocket({
        getAccessToken: () => apiClient.getAccessToken(),
        refreshSession: () => apiClient.refreshSession(),
      }),
    [apiClient],
  );
  const publicProfiles = useMemo(
    () =>
      username
        ? new HttpPublicProfileRepository(apiClient, publicProfileCache)
        : null,
    [apiClient, username],
  );
  const repository = useMemo(
    () =>
      username
        ? new HttpUserProfileRepository(
            apiClient,
            username,
            profileCache.forUser(username),
            () =>
              publicProfiles?.refreshThumbnailFor(username) ??
              Promise.resolve(),
          )
        : null,
    [apiClient, username, publicProfiles],
  );
  const createPipeline = useCallback(
    (source: RealtimeEventSource) => {
      const registry = new FrameHandlerRegistry([
        thumbnailRefreshRegistration(username),
        thumbnailReconcileRegistration,
      ]);
      const factory = new RealtimeCommandFactory(registry);
      const executor = new RealtimeCommandExecutor<ThumbnailRefreshContext>(
        systemRealtimeScheduler,
        session => ({
          session,
          clock: systemRealtimeScheduler,
          thumbnails: publicProfiles
            ? {
                refreshThumbnail: async (notice, session) => {
                  if (repository?.hasPendingAvatar()) {
                    await repository.reconcileAvatarAttempt(notice.uploadId);
                    return {
                      status:
                        session.isActive() && !repository.hasPendingAvatar()
                          ? 'success'
                          : 'cancelled',
                    };
                  }
                  return publicProfiles.refreshThumbnail(notice, session);
                },
              }
            : undefined,
          reconcileThumbnail:
            publicProfiles?.reconcileThumbnailFor.bind(publicProfiles),
        }),
      );
      return new RealtimeCommandPipeline(source, factory, executor);
    },
    [publicProfiles, repository, username],
  );
  useEffect(() => () => repository?.dispose(), [repository]);
  useEffect(() => () => publicProfiles?.dispose(), [publicProfiles]);
  const blocks = useMemo(
    () => (username ? new HttpBlockRepository(apiClient) : null),
    [apiClient, username],
  );
  const content = (
    <BlocksProvider key={username ?? 'anonymous'} repository={blocks}>
      <ProfileProvider repository={repository} publicProfiles={publicProfiles}>
        {children}
      </ProfileProvider>
    </BlocksProvider>
  );
  return status === 'authenticated' ? (
    <RealtimeProvider
      key={
        deviceSessionRevision === undefined
          ? (username ?? 'authenticated-unresolved')
          : `device-${deviceSessionRevision}`
      }
      createRuntime={createRuntime}
      createPipeline={createPipeline}
      ownUsername={username ?? undefined}>
      {content}
    </RealtimeProvider>
  ) : (
    content
  );
}

const styles = StyleSheet.create({
  // Gesture Handler necesita un root propio en Android/iOS para los gestures
  // nativos (drag & drop del sidebar de canales).
  gestureRoot: {
    flex: 1,
  },
  // Pinta la pantalla completa: el hueco que aparece un instante mientras se
  // acomoda el teclado queda del color de fondo de la app en vez del blanco
  // nativo de la ventana. El fondo tiene que estar en este contenedor (que no
  // se encoge), no en el KeyboardAvoidingView.
  root: {
    flex: 1,
    backgroundColor: colors.background,
  },
  keyboard: {
    flex: 1,
  },
  loading: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: colors.background,
  },
});
