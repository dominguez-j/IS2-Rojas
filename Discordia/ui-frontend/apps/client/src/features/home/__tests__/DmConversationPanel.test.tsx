import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';

import type {
  ChatMessage,
  DirectMessageConversation,
} from '../../server/model/ServerModel';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import {Store} from '../../../shared/repository/store';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import {DmConversationPanel} from '../view/DmConversationPanel';
import {
  fakePrivateCall,
  fakePrivateCallsState,
  fakeVoiceSession,
} from '../../voice/__tests__/fakes';
import {
  PrivateCallsContext,
  type PrivateCallsState,
} from '../../voice/viewmodel/usePrivateCalls';
import {
  VoiceSessionContext,
  type VoiceSession,
} from '../../voice/viewmodel/useVoiceSession';

const publicSummary: CachedPublicProfile = {
  username: 'micafernandez',
  profileId: 'profile-mica',
  alias: 'Mica Remota',
  description: 'Diseñadora remota.',
  state: 'idle',
  statusText: 'En una call',
  createdAt: '2023-04-18',
  fallbackColor: '#123456',
  avatarUploadId: 'upload-1',
  avatarCrop: null,
  thumbnailUri: 'blob:tn-mica',
};

function publicProfilesWith(
  summaries: Record<string, CachedPublicProfile>,
): PublicProfileRepository {
  const stores = new Map<string, Store<CachedPublicProfile, unknown>>();
  const summaryFor = jest.fn((username: string) => {
    let store = stores.get(username);
    if (!store) {
      store = new Store<CachedPublicProfile, unknown>();
      const summary = summaries[username];
      if (summary) store.pushValue(summary);
      stores.set(username, store);
    }
    return {store};
  });
  return {
    getCachedProfile: jest.fn(),
    summaryFor,
    refreshSummary: jest.fn().mockResolvedValue(undefined),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
    getProfileSummary: jest.fn(),
    getProfile: jest.fn(),
    dispose: jest.fn(),
  } as unknown as PublicProfileRepository;
}

const conversation: DirectMessageConversation = {
  id: 'mica',
  name: 'Mica Fernández',
  initials: 'MF',
  color: '#8B5CF6',
  state: 'online',
  lastMessagePreview: 'Dale, nos vemos a las 9',
  username: 'micafernandez',
  description: 'Diseñadora de producto.',
  createdAt: '2023-04-18',
};

const message: ChatMessage = {
  id: 'dm-1',
  authorId: 'user-1',
  authorName: 'Usuario',
  authorInitials: 'US',
  authorColor: '#2DD4A8',
  isCurrentUser: true,
  text: 'Hola Mica',
  time: 'Ahora',
};

/** Controles de audio de la barra de voz; los tests de llamadas los sobreescriben cuando los miran. */
const audioProps = {
  muted: false,
  deafened: false,
  onToggleMute: () => {},
  onToggleDeafen: () => {},
};

describe('DmConversationPanel', () => {
  it('muestra la conversación elegida y el estado vacío de mensajes', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    expect(screen.getAllByText('Mica Fernández').length).toBeGreaterThan(0);
    expect(
      screen.getByText(
        'Este es el comienzo de tu conversación. Los mensajes se guardan en el servidor y el destinatario los recibe en tiempo real.',
      ),
    ).toBeTruthy();
  });

  it('usa el alias y la miniatura del catálogo público en el encabezado y el perfil', async () => {
    await render(
      <ProfileProvider
        repository={null}
        publicProfiles={publicProfilesWith({micafernandez: publicSummary})}>
        <DmConversationPanel
          conversation={conversation}
          draft=""
          onChangeDraft={jest.fn()}
          {...audioProps}
        />
      </ProfileProvider>,
    );

    expect((await screen.findAllByText('Mica Remota')).length).toBeGreaterThan(
      0,
    );
    expect(screen.getByTestId('dm-header-avatar-image').props.source).toEqual({
      uri: 'blob:tn-mica',
    });
    expect(screen.getByTestId('dm-profile-avatar-image').props.source).toEqual({
      uri: 'blob:tn-mica',
    });
    expect(
      screen.getByPlaceholderText('Escribir a Mica Remota'),
    ).toBeOnTheScreen();
  });

  it('aplica el recorte del avatar en el encabezado, el chat vacío y la foto ampliada', async () => {
    const avatarCrop = {
      width: 800,
      height: 600,
      centerX: 5000,
      centerY: 5000,
      radius: 8000,
    };
    await render(
      <ProfileProvider
        repository={null}
        publicProfiles={publicProfilesWith({
          micafernandez: {...publicSummary, avatarCrop},
        })}>
        <DmConversationPanel
          conversation={conversation}
          draft=""
          onChangeDraft={jest.fn()}
          {...audioProps}
        />
      </ProfileProvider>,
    );
    await screen.findAllByText('Mica Remota');

    // Con recorte, el Avatar escala la imagen según las medidas declaradas y la
    // posiciona en absoluto; sin recorte la mostraría entera del tamaño del círculo.
    const cropped = (size: number) =>
      expect.objectContaining({
        position: 'absolute',
        width: (size * 800) / 480,
        height: (size * 600) / 480,
      });
    expect(screen.getByTestId('dm-header-avatar-image').props.style).toEqual(
      cropped(32),
    );
    expect(screen.getByTestId('dm-empty-avatar-image').props.style).toEqual(
      cropped(72),
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Ampliar avatar de Mica Remota'}),
    );
    expect(
      screen.getByTestId('dm-avatar-preview-image-image').props.style,
    ).toEqual(cropped(240));
  });

  it('abre la búsqueda de la conversación desde el encabezado', async () => {
    const onSearch = jest.fn();
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
        onSearch={onSearch}
      />,
    );

    await fireEvent.press(screen.getByTestId('dm-search-button'));

    expect(onSearch).toHaveBeenCalledTimes(1);
  });

  it('usa el alias y la miniatura del otro participante en los mensajes', async () => {
    const otherMessage: ChatMessage = {
      ...message,
      id: 'dm-2',
      authorId: 'micafernandez',
      authorName: 'micafernandez',
      isCurrentUser: false,
      text: 'Hola, ¿cómo va?',
    };

    await render(
      <ProfileProvider
        repository={null}
        publicProfiles={publicProfilesWith({micafernandez: publicSummary})}>
        <DmConversationPanel
          conversation={conversation}
          messages={[otherMessage]}
          draft=""
          onChangeDraft={jest.fn()}
          {...audioProps}
        />
      </ProfileProvider>,
    );

    expect(
      screen.getByTestId('message-avatar-dm-2-image').props.source,
    ).toEqual({
      uri: 'blob:tn-mica',
    });
    expect(screen.getAllByText('Mica Remota').length).toBeGreaterThan(0);
  });

  it('permite volver a la lista en el layout compacto', async () => {
    const onBack = jest.fn();
    await render(
      <DmConversationPanel
        conversation={conversation}
        onBack={onBack}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a los mensajes directos'}),
    );

    expect(onBack).toHaveBeenCalledTimes(1);
  });

  it('permite escribir un borrador para el contacto', async () => {
    const onChangeDraft = jest.fn();
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={onChangeDraft}
        {...audioProps}
      />,
    );

    await fireEvent.changeText(
      screen.getByPlaceholderText('Escribir a Mica Fernández'),
      'Hola Mica',
    );

    expect(onChangeDraft).toHaveBeenCalledWith('mica', 'Hola Mica');
  });

  it('permite cargar mensajes anteriores', async () => {
    const onLoadOlderMessages = jest.fn();
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
        messages={[message]}
        hasOlderMessages
        onLoadOlderMessages={onLoadOlderMessages}
      />,
    );

    await fireEvent.press(screen.getByTestId('load-older-messages'));

    expect(onLoadOlderMessages).toHaveBeenCalledTimes(1);
  });

  it('aumenta la altura del input al escribir varias líneas', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft="Hola"
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );
    const input = screen.getByTestId('message-input');
    // El estilo no depende de la medición: si el padding o la alineación
    // cambiaran con la altura, Android entraría en bucle y el placeholder
    // tiembla. Solo crece la caja.
    expect(input.props.textAlignVertical).toBe('top');
    expect(input.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({lineHeight: 20, paddingVertical: 8}),
      ]),
    );
    await fireEvent(input, 'contentSizeChange', {
      nativeEvent: {contentSize: {height: 84, width: 300}},
    });

    expect(input.props.multiline).toBe(true);
    expect(input.props.textAlignVertical).toBe('top');
    expect(input.props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({height: 84})]),
    );

    await fireEvent(input, 'contentSizeChange', {
      nativeEvent: {contentSize: {height: 200, width: 300}},
    });
    expect(input.props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({height: 120})]),
    );
    expect(input.props.textAlignVertical).toBe('top');
    expect(input.props.scrollEnabled).toBe(true);
    expect(input.props.onScroll).toEqual(expect.any(Function));
    expect(screen.getByTestId('message-input-viewport').props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({height: 120})]),
    );

    await fireEvent(input, 'contentSizeChange', {
      nativeEvent: {contentSize: {height: 48, width: 300}},
    });
    expect(input.props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({height: 48})]),
    );

    await fireEvent.changeText(input, '');
    expect(input.props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({height: 36})]),
    );
  });

  it('muestra controles para adjuntar, insertar emojis y enviar', async () => {
    const onSubmit = jest.fn();
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft="Hola"
        onChangeDraft={jest.fn()}
        {...audioProps}
        onSubmit={onSubmit}
      />,
    );

    expect(screen.getByRole('button', {name: 'Adjuntar archivo'})).toBeTruthy();
    expect(
      screen.getByRole('button', {name: 'Insertar emoji en el mensaje'}),
    ).toBeTruthy();
    const sendButton = screen.getByRole('button', {name: 'Enviar mensaje'});
    expect(sendButton.props.accessibilityState.disabled).toBe(false);
    await fireEvent.press(sendButton);
    expect(onSubmit).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('message-input').props.submitBehavior).toBe(
      'submit',
    );
  });

  it('muestra los mensajes enviados dentro de la conversación', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
        messages={[message]}
        currentUserName="Nico"
        currentUserInitials="NI"
      />,
    );

    expect(screen.getByText('Hola Mica')).toBeTruthy();
    expect(screen.getByText('Nico')).toBeTruthy();
    expect(screen.getByText('Ahora')).toBeTruthy();
    expect(
      screen.queryByText(/Este es el comienzo de tu conversación/),
    ).toBeNull();
  });

  it('al tocar el nombre del contacto en un mensaje abre su perfil público', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
        messages={[
          message,
          {
            ...message,
            id: 'dm-2',
            authorId: 'user-2',
            isCurrentUser: false,
            authorName: 'Mica Fernández',
            authorInitials: 'MF',
          },
        ]}
      />,
    );

    // Solo el otro participante tiene perfil público disponible en este panel.
    expect(
      screen.queryByRole('button', {name: 'Ver perfil de Usuario'}),
    ).toBeNull();
    expect(screen.queryByTestId('member-profile-card')).toBeNull();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Ver perfil de Mica Fernández'}),
    );

    expect(screen.getByTestId('member-profile-card')).toBeOnTheScreen();
  });

  it('abre el perfil público desde el nombre de la barra superior', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    expect(screen.queryByTestId('member-profile-card')).toBeNull();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Abrir el perfil de Mica Fernández'}),
    );

    expect(screen.getByTestId('member-profile-card')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('member-profile-close'));

    expect(screen.queryByTestId('member-profile-card')).toBeNull();
  });

  it('inserta un emoji en el borrador del mensaje directo', async () => {
    const onChangeDraft = jest.fn();
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft="Hola "
        onChangeDraft={onChangeDraft}
        {...audioProps}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Insertar emoji en el mensaje'}),
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Emoji 😀'}));

    expect(onChangeDraft).toHaveBeenCalledWith('mica', 'Hola 😀');
  });

  it('muestra el perfil por defecto y permite ocultarlo desde el encabezado', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    expect(screen.getByText('Perfil')).toBeTruthy();
    expect(screen.getByText('@micafernandez')).toBeTruthy();
    expect(screen.getByText('18 de abril de 2023')).toBeTruthy();
    expect(screen.getByRole('button', {name: 'Ocultar perfil'})).toBeTruthy();

    await fireEvent.press(screen.getByRole('button', {name: 'Ocultar perfil'}));

    expect(screen.queryByText('Perfil')).toBeNull();
    expect(screen.getByRole('button', {name: 'Mostrar perfil'})).toBeTruthy();

    await fireEvent.press(screen.getByRole('button', {name: 'Mostrar perfil'}));
    expect(screen.getByText('Perfil')).toBeTruthy();
  });

  it('abre el perfil completo desde el panel de perfil del DM', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Ver perfil completo de Mica Fernández',
      }),
    );

    expect(screen.queryByTestId('member-profile-custom-status')).toBeNull();
    expect(screen.getByTestId('member-profile-close')).toBeTruthy();
  });

  it('vuelve del perfil al chat en el layout compacto', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
        compact
      />,
    );

    await fireEvent.press(screen.getByRole('button', {name: 'Mostrar perfil'}));
    expect(screen.getByText('Perfil')).toBeTruthy();

    await fireEvent.press(screen.getByRole('button', {name: 'Volver al chat'}));

    expect(
      screen.getByPlaceholderText('Escribir a Mica Fernández'),
    ).toBeTruthy();
  });

  it('amplía la foto en el centro y permite cerrarla', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Ampliar avatar de Mica Fernández',
      }),
    );

    expect(
      screen.getByRole('button', {name: 'Cerrar foto de Mica Fernández'}),
    ).toBeTruthy();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Cerrar foto de Mica Fernández'}),
    );

    expect(
      screen.queryByRole('button', {name: 'Cerrar foto de Mica Fernández'}),
    ).toBeNull();
  });

  it('amplía también la foto desde el perfil', async () => {
    await render(
      <DmConversationPanel
        conversation={conversation}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Ampliar foto del perfil de Mica Fernández',
      }),
    );

    expect(
      screen.getByRole('button', {name: 'Cerrar foto de Mica Fernández'}),
    ).toBeTruthy();
  });

  it('amplía solo la foto, sin anillo de presencia ni nombre', async () => {
    await render(
      <DmConversationPanel
        conversation={{...conversation, state: 'idle'}}
        draft=""
        onChangeDraft={jest.fn()}
        {...audioProps}
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Ampliar foto del perfil de Mica Fernández',
      }),
    );

    expect(
      screen.getByTestId('dm-avatar-preview-image').props.style,
    ).not.toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#F5A524'}),
      ]),
    );
    expect(
      screen.getByTestId('dm-avatar-preview-content'),
    ).not.toHaveTextContent('Mica Fernández');
    expect(
      screen.queryByTestId('dm-avatar-preview-image-container'),
    ).toBeNull();
  });
});

describe('DmConversationPanel - llamadas privadas', () => {
  const peerArgs = {
    conversationId: 'mica',
    username: 'micafernandez',
    name: 'Mica Fernández',
  };

  async function renderWithCalls(
    calls: Partial<PrivateCallsState> = {},
    session: Partial<VoiceSession> = {},
    target: DirectMessageConversation = conversation,
    audio: Partial<typeof audioProps> = {},
  ) {
    const state = fakePrivateCallsState(calls);
    await render(
      <VoiceSessionContext.Provider value={fakeVoiceSession(session)}>
        <PrivateCallsContext.Provider value={state}>
          <DmConversationPanel
            conversation={target}
            draft=""
            onChangeDraft={jest.fn()}
            {...audioProps}
            {...audio}
          />
        </PrivateCallsContext.Provider>
      </VoiceSessionContext.Provider>,
    );
    return state;
  }

  it('un borrador no inicia la llamada: deja el aviso de mandar primero un mensaje', async () => {
    const state = await renderWithCalls(
      {},
      {},
      {...conversation, id: 'draft:micafernandez'},
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Llamar a Mica Fernández'}),
    );
    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Iniciar videollamada con Mica Fernández',
      }),
    );

    expect(state.notify).toHaveBeenCalledTimes(2);
    expect(state.notify).toHaveBeenLastCalledWith(
      'draft:micafernandez',
      'Para llamar a Mica Fernández, primero mandale un mensaje.',
    );
    expect(state.start).not.toHaveBeenCalled();
  });

  it('el panel de la llamada recibe el estado de audio y lo usa para silenciar y ensordecer', async () => {
    const onToggleMute = jest.fn();
    const onToggleDeafen = jest.fn();
    await renderWithCalls(
      {
        phase: 'active',
        current: fakePrivateCall({conversationId: 'mica', status: 'ACTIVE'}),
      },
      {status: 'connected'},
      conversation,
      {onToggleMute, onToggleDeafen},
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Silenciar micrófono'}),
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Ensordecer'}));

    expect(onToggleMute).toHaveBeenCalledTimes(1);
    expect(onToggleDeafen).toHaveBeenCalledTimes(1);
  });

  it('muestra que está videollamando cuando la llamada saliente es de video', async () => {
    await renderWithCalls({
      phase: 'outgoing',
      current: fakePrivateCall({conversationId: 'mica', video: true}),
    });

    expect(
      screen.getByText('Videollamando a Mica Fernández…'),
    ).toBeOnTheScreen();
  });

  it('llama con audio desde el botón de llamada y con video desde el de videollamada', async () => {
    const state = await renderWithCalls();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Llamar a Mica Fernández'}),
    );
    expect(state.start).toHaveBeenLastCalledWith(peerArgs, {video: false});

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Iniciar videollamada con Mica Fernández',
      }),
    );
    expect(state.start).toHaveBeenLastCalledWith(peerArgs, {video: true});
  });

  it('sin voz disponible deshabilita las dos llamadas', async () => {
    const state = await renderWithCalls({available: false});

    expect(
      screen.getByRole('button', {name: 'Llamar a Mica Fernández'}),
    ).toBeDisabled();
    expect(
      screen.getByRole('button', {
        name: 'Iniciar videollamada con Mica Fernández',
      }),
    ).toBeDisabled();
    expect(state.start).not.toHaveBeenCalled();
  });

  it('con otra llamada en curso deshabilita las dos llamadas y no inicia otra', async () => {
    const state = await renderWithCalls({
      phase: 'active',
      current: fakePrivateCall({conversationId: 'otra', status: 'ACTIVE'}),
    });

    expect(
      screen.getByRole('button', {name: 'Llamar a Mica Fernández'}),
    ).toBeDisabled();
    expect(
      screen.getByRole('button', {
        name: 'Iniciar videollamada con Mica Fernández',
      }),
    ).toBeDisabled();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Llamar a Mica Fernández'}),
    );
    expect(state.start).not.toHaveBeenCalled();
  });

  it('muestra el panel de la llamada en la conversación de la llamada', async () => {
    await renderWithCalls({
      phase: 'outgoing',
      current: fakePrivateCall({conversationId: 'mica'}),
    });

    expect(screen.getByText('Llamando a Mica Fernández…')).toBeOnTheScreen();
  });

  it('no muestra el panel de una llamada de otra conversación', async () => {
    await renderWithCalls({
      phase: 'outgoing',
      current: fakePrivateCall({conversationId: 'otra'}),
    });

    expect(screen.queryByTestId('private-call-panel')).toBeNull();
  });
});

it('abre el adjunto de un mensaje directo mediante el callback compartido', async () => {
  const onDownloadAttachment = jest.fn().mockResolvedValue(undefined);
  const uploadId = '55555555-5555-4555-8555-555555555555';
  await render(
    <DmConversationPanel
      conversation={conversation}
      draft=""
      onChangeDraft={jest.fn()}
      {...audioProps}
      onDownloadAttachment={onDownloadAttachment}
      messages={[
        {
          ...message,
          text: '',
          attachment: {uploadId, filename: 'informe.pdf', status: 'confirmed'},
        },
      ]}
    />,
  );

  await fireEvent.press(
    screen.getByRole('link', {name: 'Descargar informe.pdf'}),
    {
      stopPropagation: jest.fn(),
    },
  );
  expect(onDownloadAttachment).toHaveBeenCalledWith(
    uploadId,
    expect.any(AbortSignal),
  );
});
