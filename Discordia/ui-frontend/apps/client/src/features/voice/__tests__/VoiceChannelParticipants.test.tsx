import {fireEvent, render, screen} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';
import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';
import {
  useCachedOwnProfile,
  usePublicProfiles,
} from '../../../shared/profile/ProfileProvider';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import {VoiceChannelParticipants} from '../view/VoiceChannelParticipants';
import {
  VoiceSessionContext,
  type VoiceSession,
} from '../viewmodel/useVoiceSession';

jest.mock('../../../shared/profile/ProfileProvider', () => ({
  useCachedOwnProfile: jest.fn(),
  usePublicProfiles: jest.fn(),
}));

const colorOf = (username: string) =>
  StyleSheet.flatten(
    screen.getByTestId('voice-sidebar-avatar-' + username).props.style,
  ).backgroundColor;

it('muestra la TN del catálogo y conserva el orden por username entre actualizaciones', async () => {
  const ensureSummaries = jest.fn().mockResolvedValue(undefined);
  const summaries = new Map([
    ['ana', {thumbnailUri: 'memory:ana', fallbackColor: '#123456'}],
  ]);
  jest.mocked(usePublicProfiles).mockReturnValue({
    ensureSummaries,
    summaryFor: (username: string) => ({
      store: {value: {value: summaries.get(username)}},
    }),
  } as unknown as PublicProfileRepository);
  jest.mocked(useCachedOwnProfile).mockReturnValue(null);

  const ana = {username: 'ana', muted: false};
  const zoe = {username: 'zoe', muted: false};
  const {rerender} = await render(
    <VoiceChannelParticipants channelId="voice-1" participants={[zoe, ana]} />,
  );
  const labels = () =>
    screen
      .getByLabelText('Participantes conectados')
      .children.map(row =>
        typeof row === 'string' ? row : row.props.accessibilityLabel,
      );

  expect(labels()).toEqual(['ana', 'zoe']);
  expect(
    screen.getByTestId('voice-sidebar-avatar-ana-image').props.source,
  ).toEqual({uri: 'memory:ana'});
  expect(colorOf('zoe')).toBe(DEFAULT_AVATAR_FALLBACK_COLOR);

  await rerender(
    <VoiceChannelParticipants
      channelId="voice-1"
      participants={[ana, {...zoe, muted: true}]}
    />,
  );
  expect(labels()).toEqual(['ana', 'zoe, micrófono silenciado']);
  expect(ensureSummaries).toHaveBeenCalledTimes(1);
  await fireEvent(
    screen.getByTestId('voice-sidebar-avatar-ana-image'),
    'error',
  );
  expect(screen.queryByTestId('voice-sidebar-avatar-ana-image')).toBeNull();
  expect(colorOf('ana')).toBe('#123456');
});

it('usa el color del participante sin TN antes que el de la cuenta activa', async () => {
  jest.mocked(useCachedOwnProfile).mockReturnValue({
    username: 'me',
    alias: 'Me',
    description: '',
    state: 'online',
    fallbackColor: '#abcdef',
    photo: null,
    avatarCrop: null,
  });
  jest.mocked(usePublicProfiles).mockReturnValue({
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
    summaryFor: (username: string) => ({
      store: {
        value: {
          value:
            username === 'ana'
              ? {fallbackColor: '#123456', thumbnailUri: null}
              : null,
        },
      },
    }),
  } as unknown as PublicProfileRepository);
  await render(
    <VoiceChannelParticipants
      channelId="voice-1"
      participants={[
        {username: 'zoe', muted: false},
        {username: 'ana', muted: false},
      ]}
    />,
  );
  expect(colorOf('ana')).toBe('#123456');
  expect(colorOf('zoe')).toBe('#abcdef');
});

it('muestra el alias de cada participante y el username si no tiene perfil cargado', async () => {
  jest.mocked(useCachedOwnProfile).mockReturnValue(null);
  jest.mocked(usePublicProfiles).mockReturnValue({
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
    summaryFor: (username: string) => ({
      store: {
        value: {
          value:
            username === 'ana'
              ? {alias: 'Anita', fallbackColor: '#123456'}
              : null,
        },
      },
    }),
  } as unknown as PublicProfileRepository);

  await render(
    <VoiceChannelParticipants
      channelId="voice-1"
      participants={[
        {username: 'ana', muted: true},
        {username: 'zoe', muted: false},
      ]}
    />,
  );

  expect(screen.getByText('Anita')).toBeOnTheScreen();
  expect(
    screen.getByLabelText('Anita, micrófono silenciado'),
  ).toBeOnTheScreen();
  expect(screen.getByText('zoe')).toBeOnTheScreen();
});

it('indica quién comparte pantalla, tiene la cámara prendida o está ensordecido', async () => {
  jest.mocked(useCachedOwnProfile).mockReturnValue(null);
  jest.mocked(usePublicProfiles).mockReturnValue({
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
    summaryFor: () => ({store: {value: {value: null}}}),
  } as unknown as PublicProfileRepository);

  await render(
    <VoiceChannelParticipants
      channelId="voice-1"
      participants={[
        {username: 'ana', muted: false, screenSharing: true, camera: true},
        {username: 'leo', muted: true, deafened: true},
        {username: 'zoe', muted: false},
      ]}
    />,
  );

  expect(
    screen.getByLabelText('ana, compartiendo pantalla, con cámara'),
  ).toBeOnTheScreen();
  // Ensordecido reemplaza al micrófono silenciado, que ya implica.
  expect(screen.getByLabelText('leo, ensordecido')).toBeOnTheScreen();
  expect(screen.getByLabelText('zoe')).toBeOnTheScreen();
});

describe('quién habla', () => {
  beforeEach(() => {
    jest.mocked(useCachedOwnProfile).mockReturnValue(null);
    jest.mocked(usePublicProfiles).mockReturnValue({
      ensureSummaries: jest.fn().mockResolvedValue(undefined),
      summaryFor: () => ({store: {value: {value: null}}}),
    } as unknown as PublicProfileRepository);
  });

  /** Sesión conectada al canal voice-1 donde ana está hablando. */
  const session = {
    status: 'connected',
    room: {channelId: 'voice-1'},
    participants: [
      {username: 'ana', muted: false, speaking: true},
      {username: 'zoe', muted: false, speaking: false},
    ],
  } as unknown as VoiceSession;
  const listed = [
    {username: 'ana', muted: false},
    {username: 'zoe', muted: false},
  ];

  it('marca a quien habla en el canal en el que está el usuario', async () => {
    await render(
      <VoiceSessionContext.Provider value={session}>
        <VoiceChannelParticipants channelId="voice-1" participants={listed} />
      </VoiceSessionContext.Provider>,
    );

    expect(screen.getByTestId('voice-sidebar-speaking-ana')).toBeOnTheScreen();
    expect(screen.queryByTestId('voice-sidebar-speaking-zoe')).toBeNull();
  });

  it('en otro canal no sabe quién habla y no marca a nadie', async () => {
    await render(
      <VoiceSessionContext.Provider value={session}>
        <VoiceChannelParticipants channelId="voice-2" participants={listed} />
      </VoiceSessionContext.Provider>,
    );

    expect(screen.queryByTestId('voice-sidebar-speaking-ana')).toBeNull();
  });
});
