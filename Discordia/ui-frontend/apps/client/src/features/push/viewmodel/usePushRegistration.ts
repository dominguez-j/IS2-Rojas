export type PushPauseSettings = {
  paused?: boolean;
  busy: boolean;
  setPaused(paused: boolean): Promise<void>;
};

export type PushRegistrationState = {
  /**
   * `prompt`: la plataforma permite solicitar el permiso de notificaciones.
   * `dismissed`: el usuario eligió "Ahora no" o cerró el aviso de error.
   */
  status:
    | 'unsupported'
    | 'prompt'
    | 'registering'
    | 'enabled'
    | 'denied'
    | 'error'
    | 'dismissed';
  enable(): Promise<void>;
  dismiss(): void;
  pauseSettings?: PushPauseSettings;
};

// Web and Android implementations are resolved by Metro.
export function usePushRegistration(): PushRegistrationState {
  return {status: 'unsupported', enable: async () => {}, dismiss: () => {}};
}
