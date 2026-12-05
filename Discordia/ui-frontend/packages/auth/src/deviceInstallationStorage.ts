export type DeviceInstallation = {credential?: string; lastUsername?: string};

export type DeviceInstallationStore = {
  read(): Promise<DeviceInstallation>;
  write(installation: DeviceInstallation): Promise<void>;
};

export const deviceInstallationStorage: DeviceInstallationStore = {
  async read() {
    return {};
  },
  async write() {
    throw new Error('Almacenamiento de instalación no disponible');
  },
};
