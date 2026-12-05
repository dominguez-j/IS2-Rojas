import type {DevicePinStore} from './devicePinStorage';

// El PIN es un acceso rápido de mobile: en web no hay almacenamiento seguro para el secreto.
export const devicePinStorage: DevicePinStore = {
  isSupported: false,
  async getOrCreateDeviceId(): Promise<string> {
    throw new Error('El ingreso con PIN solo está disponible en mobile');
  },
  async getCredentials() {
    return null;
  },
  async saveCredentials(): Promise<void> {
    throw new Error('El ingreso con PIN solo está disponible en mobile');
  },
};
