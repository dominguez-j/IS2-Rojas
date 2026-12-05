export type Environment = 'development' | 'staging' | 'production';

export function getEnvironment(): Environment {
  const value = process.env.EXPO_PUBLIC_ENVIRONMENT;
  if (value === 'staging' || value === 'production') {
    return value;
  }
  return 'development';
}

export function isDevelopment(): boolean {
  return getEnvironment() === 'development';
}

export function getApiBaseUrl(): string {
  const raw = process.env.EXPO_PUBLIC_API_URL;

  if (!raw) {
    throw new Error(
      'EXPO_PUBLIC_API_URL no está definido. Copiá .env.example a .env y configurá la URL del gateway.',
    );
  }

  return raw.replace(/\/+$/, '');
}

export type GoogleOAuthClientIds = {
  webClientId?: string;
  androidClientId?: string;
  iosClientId?: string;
};

/**
 * Client IDs públicos de Google OAuth (uno por plataforma). No son secretos:
 * Google los expone en el navegador igual. Si faltan, el login con Google
 * queda oculto en esa plataforma.
 */
export function getGoogleOAuthClientIds(): GoogleOAuthClientIds {
  return {
    webClientId: process.env.EXPO_PUBLIC_GOOGLE_WEB_CLIENT_ID || undefined,
    androidClientId:
      process.env.EXPO_PUBLIC_GOOGLE_ANDROID_CLIENT_ID || undefined,
    iosClientId: process.env.EXPO_PUBLIC_GOOGLE_IOS_CLIENT_ID || undefined,
  };
}

/**
 * Origen de los endpoints `/api/v1/auth/*` en web. En producción es `/` (mismo origen):
 * Vercel reenvía `/api/v1/auth/*` al gateway, así la cookie HttpOnly del
 * refresh token es de primera parte. Si no está definido, se usa el gateway.
 */
export function getAuthBaseUrl(): string {
  const raw = process.env.EXPO_PUBLIC_AUTH_URL;

  if (!raw) {
    return getApiBaseUrl();
  }

  return raw.replace(/\/+$/, '');
}

/**
 * URL pública del cliente web (Vercel). Native la usa para armar
 * links que se puedan abrir desde cualquier dispositivo, como los de invitación
 * a un servidor. Web no la necesita: usa el origen desde el que se sirve.
 */
export function getPublicWebUrl(): string | undefined {
  const raw = process.env.EXPO_PUBLIC_WEB_URL;
  return raw ? raw.replace(/\/+$/, '') : undefined;
}

export function isDeviceAccountSwitcherEnabled(): boolean {
  return process.env.EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED !== 'false';
}

export function isAccountPushEnabled(): boolean {
  return process.env.EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED !== 'false';
}

export function isAccountPushSimulationEnabled(): boolean {
  return (
    isDevelopment() &&
    process.env.EXPO_PUBLIC_ACCOUNT_PUSH_SIMULATION_ENABLED === 'true'
  );
}

export function isPushMutesEnabled(): boolean {
  return process.env.EXPO_PUBLIC_PUSH_MUTES_ENABLED !== 'false';
}

export function isAndroidPushEnabled(): boolean {
  return process.env.EXPO_PUBLIC_ANDROID_PUSH_ENABLED !== 'false';
}

export function getWebPushConfig(): {enabled: boolean; publicKey?: string} {
  return {
    enabled: process.env.EXPO_PUBLIC_WEB_PUSH_ENABLED !== 'false',
    publicKey: process.env.EXPO_PUBLIC_WEB_PUSH_VAPID_PUBLIC_KEY || undefined,
  };
}

/**
 * Inactividad tras la cual el estado pasa a "Ausente" automáticamente. Sin configurar (o con un
 * valor menor a 10 segundos) devuelve `undefined` y se usa el valor por defecto del perfil.
 */
export function getIdleTimeoutMs(): number | undefined {
  const configured = Number(process.env.EXPO_PUBLIC_IDLE_TIMEOUT_MS);
  return Number.isFinite(configured) && configured >= 10_000
    ? configured
    : undefined;
}
