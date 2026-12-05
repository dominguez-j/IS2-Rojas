const CALL_ACTIONS = [
  {action: 'join-call', title: 'Unirse'},
  {action: 'reject-call', title: 'Rechazar'},
];

self.addEventListener('push', event => {
  let payload = {};
  try {
    payload = event.data ? event.data.json() : {};
  } catch {
    payload = {};
  }
  const data =
    payload.data && typeof payload.data === 'object' ? payload.data : {};
  if (data.scope === 'call') {
    const deadline = Date.parse(
      typeof data.expiresAt === 'string' ? data.expiresAt : '',
    );
    if (!Number.isFinite(deadline) || deadline <= Date.now()) return;
  }
  const recipient =
    typeof data.recipientUsername === 'string'
      ? data.recipientUsername.trim()
      : '';
  const alias =
    typeof data.recipientAlias === 'string' ? data.recipientAlias.trim() : '';
  const title = payload.title || 'Discordia';
  const id = data.messageId
    ? `discordia-message-${data.messageId}`
    : 'discordia-message';
  // Un grupo estable evita llenar la bandeja con un aviso por cada mensaje.
  // Los payloads viejos conservan el comportamiento anterior por mensaje.
  const group =
    typeof data.notificationGroup === 'string'
      ? data.notificationGroup.trim()
      : '';
  const environment =
    typeof data.environment === 'string' ? data.environment : '';
  const tag = group
    ? `discordia-group:${JSON.stringify([environment, recipient, group])}`
    : recipient
      ? data.messageId
        ? `${id}:${JSON.stringify([environment, recipient])}`
        : undefined
      : id;
  event.waitUntil(
    self.registration.showNotification(
      recipient ? `${alias || recipient} · ${title}` : title,
      {
        body: payload.body || 'Tenés un mensaje nuevo.',
        icon: '/notification-icon.png',
        badge: '/notification-icon.png',
        tag,
        data,
        ...(data.scope === 'call' && self.Notification?.maxActions > 0
          ? {actions: CALL_ACTIONS.slice(0, self.Notification.maxActions)}
          : {}),
      },
    ),
  );
});

self.addEventListener('notificationclick', event => {
  event.notification.close();
  const data = event.notification.data || {};
  const params = new URLSearchParams();
  const isCall = data.scope === 'call';
  if (isCall) {
    const fields = {
      callPushId: data.callId,
      callPushRecipient: data.recipientUsername,
      callPushEnvironment: data.environment,
      callPushExpiresAt: data.expiresAt,
    };
    for (const [key, value] of Object.entries(fields)) {
      if (typeof value === 'string') params.set(key, value);
    }
  }
  // F4 resolverá la cuenta antes de abrir el destino.
  if (
    typeof data.recipientUsername !== 'string' ||
    !data.recipientUsername.trim()
  ) {
    if (data.scope === 'channel') {
      if (data.serverId) params.set('serverId', data.serverId);
      if (data.channelId) params.set('channelId', data.channelId);
    } else if (data.scope === 'dm' && data.conversationId) {
      params.set('conversationId', data.conversationId);
    }
  }
  const target = `/home${params.size ? `?${params.toString()}` : ''}`;
  event.waitUntil(
    (async () => {
      // navigate() solo funciona en pestañas que este service worker controla; una abierta antes
      // de registrarlo la rechaza. Si ninguna se puede llevar al destino, se abre una nueva.
      const windows = await self.clients.matchAll({
        type: 'window',
        includeUncontrolled: !isCall,
      });
      for (const client of windows) {
        if (new URL(client.url).origin !== self.location.origin) continue;
        try {
          if (isCall) {
            await client.focus();
            client.postMessage({
              type: 'discordia:incoming-call',
              data,
              action: event.action,
            });
            return;
          }
          const navigated = await client.navigate(target);
          if (navigated) return navigated.focus();
        } catch {
          // Pestaña no controlada: se prueba con la siguiente.
        }
      }
      return self.clients.openWindow(target);
    })(),
  );
});
