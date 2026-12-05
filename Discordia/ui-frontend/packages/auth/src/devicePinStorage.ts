export type DevicePinCredentials = {
  deviceId: string;
  deviceSecret: string;
};

/**
 * Credenciales del ingreso con PIN. Solo existen en mobile: en web `isSupported`
 * es `false` y la opción de PIN no se ofrece.
 */
export type DevicePinStore = {
  isSupported: boolean;
  /** Devuelve el id del dispositivo, generándolo la primera vez. */
  getOrCreateDeviceId(): Promise<string>;
  getCredentials(): Promise<DevicePinCredentials | null>;
  saveCredentials(credentials: DevicePinCredentials): Promise<void>;
};

export const devicePinStorage: DevicePinStore = {
  isSupported: false,
  async getOrCreateDeviceId(): Promise<string> {
    throw new Error('devicePinStorage no implementado para esta plataforma');
  },
  async getCredentials(): Promise<DevicePinCredentials | null> {
    throw new Error('devicePinStorage no implementado para esta plataforma');
  },
  async saveCredentials(): Promise<void> {
    throw new Error('devicePinStorage no implementado para esta plataforma');
  },
};
