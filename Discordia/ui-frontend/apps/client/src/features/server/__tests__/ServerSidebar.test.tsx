import {fireEvent, render, screen} from '@testing-library/react-native';

import type {ServerSummary} from '../model/ServerModel';
import {ServerSidebar} from '../view/ServerSidebar';

const servers: ServerSummary[] = Array.from({length: 12}, (_, index) => ({
  id: `server-${index}`,
  name: `Server ${index}`,
  label: `S${index}`,
  color: '#3B82F6',
  ownerUsername: 'mateo',
}));

describe('ServerSidebar', () => {
  it('muestra el indicador propio cuando la lista de servidores desborda', async () => {
    await render(
      <ServerSidebar
        servers={servers}
        activeServerId={null}
        isHomeActive
        onSelectServer={jest.fn()}
        onSelectHome={jest.fn()}
        onCreateServer={jest.fn()}
      />,
    );

    const list = screen.getByTestId('server-list');
    expect(list.props.showsVerticalScrollIndicator).toBe(false);

    await fireEvent(list, 'layout', {
      nativeEvent: {layout: {width: 72, height: 240, x: 0, y: 0}},
    });
    await fireEvent(list, 'contentSizeChange', 72, 720);

    const indicator = screen.getByTestId('server-list-indicator');
    await fireEvent(indicator, 'layout', {
      nativeEvent: {layout: {width: 8, height: 240, x: 0, y: 0}},
    });

    expect(screen.getByTestId('server-list-indicator-thumb')).toBeOnTheScreen();
  });

  it('marca los servidores con mensajes sin leer salvo el seleccionado', async () => {
    await render(
      <ServerSidebar
        servers={servers
          .slice(0, 3)
          .map((server, index) => ({...server, hasUnread: index < 2}))}
        activeServerId="server-1"
        isHomeActive={false}
        onSelectServer={jest.fn()}
        onSelectHome={jest.fn()}
        onCreateServer={jest.fn()}
      />,
    );

    expect(screen.getByTestId('server-unread-server-0')).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {
        name: 'Servidor Server 0, con mensajes sin leer',
      }),
    ).toBeOnTheScreen();
    expect(screen.queryByTestId('server-unread-server-1')).toBeNull();
    expect(screen.queryByTestId('server-unread-server-2')).toBeNull();
  });
});

describe('ServerSidebar menciones', () => {
  it('distingue un servidor con mención sin leer del no leído normal', async () => {
    await render(
      <ServerSidebar
        servers={servers.slice(0, 3).map((server, index) => ({
          ...server,
          hasUnread: true,
          hasMention: index === 0,
          mentionCount: index === 0 ? 3 : 0,
        }))}
        activeServerId={null}
        isHomeActive={false}
        onSelectServer={jest.fn()}
        onSelectHome={jest.fn()}
        onCreateServer={jest.fn()}
      />,
    );

    expect(screen.getByTestId('server-mention-server-0')).toHaveTextContent(
      '3',
    );
    expect(screen.getByTestId('server-unread-server-1')).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {
        name: 'Servidor Server 0, con 3 menciones sin leer',
      }),
    ).toBeOnTheScreen();
  });
});
