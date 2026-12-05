import {act, render, screen, waitFor} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import {PublicProfileCatalog} from '../../profile/data/PublicProfileCatalog';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import type {ChatMessage} from '../model/ServerModel';
import {useMessageAuthors} from '../viewmodel/useMessageAuthors';
import {MessageList} from '../view/MessageList';

const message: ChatMessage = {
  id: 'm1',
  authorId: 'ana',
  authorName: 'ana',
  authorInitials: 'A',
  authorColor: '#000000',
  text: 'El texto sigue visible',
  time: '10:00',
};
const summary = (uri: string | null): CachedPublicProfile => ({
  username: 'ana',
  profileId: 'profile-ana',
  alias: 'Ana',
  description: '',
  createdAt: '2026-01-01',
  state: 'online',
  statusText: '',
  fallbackColor: '#123456',
  avatarUploadId: uri ? 'upload-' + uri : null,
  avatarCrop: null,
  thumbnailUri: uri,
});
function Messages({items = [message]}: {items?: ChatMessage[]}) {
  const displayed = useMessageAuthors(items, '#ABCDEF');
  return <MessageList channel={null} messages={displayed} />;
}
function provider(catalog: PublicProfileCatalog) {
  return {
    summaryFor: (username: string) => catalog.forUser(username),
    ensureSummaries: (names: string[]) => catalog.ensureMany(names),
  } as unknown as PublicProfileRepository;
}

it('muestra solo el skeleton del avatar sin ocultar el mensaje y luego coloca la TN', async () => {
  let resolve!: (value: CachedPublicProfile) => void;
  const catalog = new PublicProfileCatalog(
    async () => null,
    () =>
      new Promise(done => {
        resolve = done;
      }),
  );
  await render(
    <ProfileProvider repository={null} publicProfiles={provider(catalog)}>
      <Messages />
    </ProfileProvider>,
  );
  expect(screen.getByText('El texto sigue visible')).toBeOnTheScreen();
  expect(screen.getByTestId('message-avatar-loading-m1')).toBeOnTheScreen();
  await waitFor(() => expect(resolve).toBeDefined());
  await act(async () => resolve(summary('memory:new')));
  expect(screen.queryByTestId('message-avatar-loading-m1')).toBeNull();
  expect(screen.getByTestId('message-avatar-m1-image').props.source).toEqual({
    uri: 'memory:new',
  });
  expect(screen.getByText('El texto sigue visible')).toBeOnTheScreen();
  catalog.dispose();
});

it('comparte la TN cacheada de miembros, conserva una sola cabecera y reemplaza la imagen actualizada', async () => {
  let resolve!: (value: CachedPublicProfile) => void;
  const catalog = new PublicProfileCatalog(
    async () => summary('memory:cached'),
    () =>
      new Promise(done => {
        resolve = done;
      }),
  );
  const items = [message, {...message, id: 'm2', text: 'Segundo'}];
  await render(
    <ProfileProvider repository={null} publicProfiles={provider(catalog)}>
      <Messages items={items} />
    </ProfileProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('message-avatar-m1-image').props.source).toEqual({
      uri: 'memory:cached',
    }),
  );
  expect(screen.queryByTestId('message-avatar-m2')).toBeNull();
  await act(async () => resolve(summary('memory:updated')));
  expect(screen.getByTestId('message-avatar-m1-image').props.source).toEqual({
    uri: 'memory:updated',
  });
  expect(screen.getByText('Segundo')).toBeOnTheScreen();
  await act(async () => {
    catalog.forUser('ana').publishThumbnail(summary('memory:realtime'));
  });
  expect(screen.getByTestId('message-avatar-m1-image').props.source).toEqual({
    uri: 'memory:realtime',
  });
  catalog.dispose();
});

it('un autor sin perfil disponible usa el color de la cuenta y no deja un skeleton indefinido', async () => {
  const catalog = new PublicProfileCatalog(
    async () => null,
    async () => {
      throw new Error('not available');
    },
  );
  await render(
    <ProfileProvider repository={null} publicProfiles={provider(catalog)}>
      <Messages />
    </ProfileProvider>,
  );
  await waitFor(() =>
    expect(screen.queryByTestId('message-avatar-loading-m1')).toBeNull(),
  );
  expect(
    StyleSheet.flatten(screen.getByTestId('message-avatar-m1').props.style),
  ).toMatchObject({backgroundColor: '#ABCDEF'});
  expect(screen.getByText('El texto sigue visible')).toBeOnTheScreen();
  catalog.dispose();
});

it('sin TN y con perfil cacheado conserva el color del autor aunque falle el refresco', async () => {
  const catalog = new PublicProfileCatalog(
    async () => summary(null),
    async () => {
      throw new Error('not available');
    },
  );
  await render(
    <ProfileProvider repository={null} publicProfiles={provider(catalog)}>
      <Messages />
    </ProfileProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('message-avatar-m1')).toBeOnTheScreen(),
  );
  expect(
    StyleSheet.flatten(screen.getByTestId('message-avatar-m1').props.style),
  ).toMatchObject({backgroundColor: '#123456'});
  catalog.dispose();
});

it('los mensajes propios no disparan consultas públicas extra', async () => {
  const loadRemote = jest.fn().mockResolvedValue(summary('memory:own'));
  const catalog = new PublicProfileCatalog(async () => null, loadRemote);
  await render(
    <ProfileProvider repository={null} publicProfiles={provider(catalog)}>
      <Messages items={[{...message, isCurrentUser: true}]} />
    </ProfileProvider>,
  );
  expect(loadRemote).not.toHaveBeenCalled();
  expect(screen.queryByTestId('message-avatar-loading-m1')).toBeNull();
  catalog.dispose();
});
