import {buildInviteLink} from '../data/inviteLink';

// En Jest no hay manifest de Expo para resolver el scheme de la app.
jest.mock('expo-linking', () => ({
  createURL: (path: string) => `discordia://${path}`,
}));

describe('buildInviteLink (native)', () => {
  const original = process.env.EXPO_PUBLIC_WEB_URL;

  afterEach(() => {
    process.env.EXPO_PUBLIC_WEB_URL = original;
  });

  it('apunta al cliente web publicado cuando está configurado', () => {
    process.env.EXPO_PUBLIC_WEB_URL = 'https://discordia.example/';
    expect(buildInviteLink('abc_123-x')).toBe(
      'https://discordia.example/invite/abc_123-x',
    );
  });

  it('usa el deep link de la app si no hay URL pública', () => {
    delete process.env.EXPO_PUBLIC_WEB_URL;
    expect(buildInviteLink('abc123')).toBe('discordia://invite/abc123');
  });
});
