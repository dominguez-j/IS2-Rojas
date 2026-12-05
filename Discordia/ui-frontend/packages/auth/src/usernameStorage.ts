export type UsernameStore = {
  getUsername(): Promise<string | null>;
  setUsername(username: string): Promise<void>;
  clear(): Promise<void>;
};

export const usernameStorage: UsernameStore = {
  async getUsername(): Promise<string | null> {
    throw new Error('usernameStorage no implementado para esta plataforma');
  },
  async setUsername(): Promise<void> {
    throw new Error('usernameStorage no implementado para esta plataforma');
  },
  async clear(): Promise<void> {
    throw new Error('usernameStorage no implementado para esta plataforma');
  },
};
