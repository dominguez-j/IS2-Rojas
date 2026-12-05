import {fireEvent, render, screen} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import {Store} from '../../../shared/repository/store';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import {IncomingCallModal} from '../view/IncomingCallModal';
import {
  PrivateCallsContext,
  type PrivateCallsState,
} from '../viewmodel/usePrivateCalls';
import {fakePrivateCall, fakePrivateCallsState} from './fakes';

async function renderModal(
  calls: Partial<PrivateCallsState>,
  wrapper?: (tree: ReactNode) => ReactNode,
) {
  const state = fakePrivateCallsState(calls);
  const tree = (
    <PrivateCallsContext.Provider value={state}>
      <IncomingCallModal />
    </PrivateCallsContext.Provider>
  );
  await render(<>{wrapper ? wrapper(tree) : tree}</>);
  return state;
}

/** Repositorio de perfiles públicos con un único resumen, como en `DmConversationPanel.test`. */
function publicProfilesWith(
  summary: CachedPublicProfile,
): PublicProfileRepository {
  const store = new Store<CachedPublicProfile, unknown>();
  store.pushValue(summary);
  return {
    summaryFor: jest.fn(() => ({store})),
    refreshSummary: jest.fn().mockResolvedValue(undefined),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
  } as unknown as PublicProfileRepository;
}

describe('IncomingCallModal', () => {
  it('no se muestra si no hay una llamada entrante sonando', async () => {
    await renderModal({phase: 'idle'});

    expect(screen.queryByText('Te está llamando')).toBeNull();
    expect(screen.queryByRole('button', {name: 'Aceptar'})).toBeNull();
  });

  it('una llamada de voz muestra quién llama y solo rechazar o aceptar; sin perfil público usa el username', async () => {
    await renderModal({
      phase: 'incoming',
      incoming: fakePrivateCall({caller: 'ana'}),
    });

    expect(screen.getByText('ana')).toBeOnTheScreen();
    expect(screen.getByText('Te está llamando')).toBeOnTheScreen();
    expect(screen.getByRole('button', {name: 'Rechazar'})).toBeOnTheScreen();
    expect(screen.getByRole('button', {name: 'Aceptar'})).toBeOnTheScreen();
    expect(
      screen.queryByRole('button', {name: 'Aceptar con video'}),
    ).toBeNull();
    expect(
      screen.queryByRole('button', {name: 'Aceptar sin video'}),
    ).toBeNull();
  });

  it('una videollamada indica que es de video y ofrece aceptar con video, sin video y rechazar', async () => {
    await renderModal({
      phase: 'incoming',
      incoming: fakePrivateCall({video: true}),
    });

    expect(screen.getByText('Videollamada entrante')).toBeOnTheScreen();
    expect(screen.queryByText('Te está llamando')).toBeNull();
    expect(
      screen.getByRole('button', {name: 'Aceptar con video'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Aceptar sin video'}),
    ).toBeOnTheScreen();
    expect(screen.getByRole('button', {name: 'Rechazar'})).toBeOnTheScreen();
    expect(screen.queryByRole('button', {name: 'Aceptar'})).toBeNull();
  });

  it('usa el alias del perfil público de quien llama', async () => {
    const profiles = publicProfilesWith({
      username: 'ana',
      profileId: 'profile-ana',
      alias: 'Ana Remota',
      description: '',
      state: 'idle',
      statusText: '',
      createdAt: '2024-01-01',
      fallbackColor: '#123456',
      avatarUploadId: 'upload-1',
      avatarCrop: null,
      thumbnailUri: 'blob:tn-ana',
    });

    await renderModal(
      {phase: 'incoming', incoming: fakePrivateCall({caller: 'ana'})},
      tree => (
        <ProfileProvider repository={null} publicProfiles={profiles}>
          {tree}
        </ProfileProvider>
      ),
    );

    expect(screen.getByText('Ana Remota')).toBeOnTheScreen();
    expect(screen.queryByText('ana')).toBeNull();
  });

  it('rechazar llama a reject', async () => {
    const state = await renderModal({
      phase: 'incoming',
      incoming: fakePrivateCall(),
    });

    await fireEvent.press(screen.getByRole('button', {name: 'Rechazar'}));

    expect(state.reject).toHaveBeenCalledTimes(1);
    expect(state.accept).not.toHaveBeenCalled();
  });

  it('aceptar una llamada de voz entra sin video', async () => {
    const state = await renderModal({
      phase: 'incoming',
      incoming: fakePrivateCall(),
    });

    await fireEvent.press(screen.getByRole('button', {name: 'Aceptar'}));

    expect(state.accept).toHaveBeenCalledWith({video: false});
    expect(state.reject).not.toHaveBeenCalled();
  });

  it('en una videollamada aceptar con video entra con cámara y aceptar sin video entra sin ella', async () => {
    const state = await renderModal({
      phase: 'incoming',
      incoming: fakePrivateCall({video: true}),
    });

    await fireEvent.press(
      screen.getByRole('button', {name: 'Aceptar con video'}),
    );
    expect(state.accept).toHaveBeenLastCalledWith({video: true});

    await fireEvent.press(
      screen.getByRole('button', {name: 'Aceptar sin video'}),
    );
    expect(state.accept).toHaveBeenLastCalledWith({video: false});
    expect(state.reject).not.toHaveBeenCalled();
  });

  it('tocar afuera no rechaza la llamada', async () => {
    const state = await renderModal({
      phase: 'incoming',
      incoming: fakePrivateCall(),
    });

    await fireEvent.press(screen.getByTestId('incoming-call-modal-backdrop'));

    expect(state.reject).not.toHaveBeenCalled();
    expect(screen.getByText('Te está llamando')).toBeOnTheScreen();
  });
});
