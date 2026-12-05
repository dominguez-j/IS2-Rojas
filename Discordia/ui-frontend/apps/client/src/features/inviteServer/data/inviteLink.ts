import * as Linking from 'expo-linking';

import {getPublicWebUrl} from '@discordia/config';

/**
 * En native el link apunta al cliente web publicado, para que también se pueda
 * abrir desde una computadora o un teléfono sin la app. Si no hay URL pública
 * configurada (desarrollo), cae al deep link de la app (`discordia://invite/...`).
 */
export function buildInviteLink(token: string): string {
  const path = `invite/${encodeURIComponent(token)}`;
  const webUrl = getPublicWebUrl();
  return webUrl ? `${webUrl}/${path}` : Linking.createURL(path);
}
