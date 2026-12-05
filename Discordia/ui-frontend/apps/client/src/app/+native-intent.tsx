// Google vuelve a la app con `com.discordiamobile:/oauthredirect`, que ya
// consume expo-auth-session. Sin esto Expo Router intenta navegar a
// `/oauthredirect` y muestra "ruta no encontrada".
export function redirectSystemPath({path}: {path: string; initial: boolean}) {
  return path.includes('oauthredirect') ? null : path;
}
