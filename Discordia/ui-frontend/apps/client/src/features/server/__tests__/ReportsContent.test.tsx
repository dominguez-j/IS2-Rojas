import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {ModerationReport} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {ReportsContent} from '../view/components/ReportsContent';

const createdAt = '2026-10-06T12:00:00Z';

const reports: ModerationReport[] = [
  {
    id: 7,
    reporter: 'mateo',
    targetType: 'message',
    targetRef: 'm1',
    messageChannelId: 'channel-1',
    reason: 'Spam repetido',
    context: 'nico: compra seguidores',
    status: 'pending',
    createdAt,
  },
  {
    id: 8,
    reporter: 'ana',
    targetType: 'user',
    targetRef: 'vale',
    reason: 'Insultos',
    context: null,
    status: 'pending',
    createdAt,
  },
];

function repositoryMock(
  list: ModerationReport[] = [],
): jest.Mocked<ServerRepository> {
  const grouped = list.map(report => ({
    targetType: report.targetType,
    targetRef: report.targetRef,
    pendingCount: 1,
    historicalCount: 0,
    recentReports: [report],
  }));
  return {
    listReports: jest.fn().mockResolvedValue(list),
    listReportsGrouped: jest.fn().mockResolvedValue(grouped),
    resolveReport: jest.fn().mockResolvedValue({}),
    resolveReportWithActions: jest.fn().mockResolvedValue({}),
  } as unknown as jest.Mocked<ServerRepository>;
}

async function renderContent(list: ModerationReport[] = []) {
  const repository = repositoryMock(list);
  await render(
    <ToastProvider>
      <ReportsContent
        serverId="server-1"
        repository={repository}
        testID="settings-reports-content"
      />
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('settings-reports-content')).toBeOnTheScreen(),
  );
  return repository;
}

describe('ReportsContent (ajustes → reportes)', () => {
  it('lista los reportes pendientes con reporter, objetivo y motivo', async () => {
    await renderContent(reports);

    expect(screen.getByTestId('report-7')).toBeOnTheScreen();
    expect(screen.getByText('@mateo reportó este contenido')).toBeOnTheScreen();
    expect(screen.getByText('Motivo: Spam repetido')).toBeOnTheScreen();
    expect(screen.getByText('Mensaje: compra seguidores')).toBeOnTheScreen();
    expect(screen.getByText('Mensaje reportado')).toBeOnTheScreen();
    expect(screen.getByText('@ana reportó este contenido')).toBeOnTheScreen();
    expect(screen.getByText('Usuario reportado: @vale')).toBeOnTheScreen();
  });

  it('resuelve un reporte y lo saca de la lista', async () => {
    const repository = await renderContent(reports);

    await fireEvent.press(
      screen.getByTestId('report-group-resolve-message-m1'),
    );
    await fireEvent.press(screen.getByTestId('report-action-resolve_only'));

    await waitFor(() =>
      expect(repository.resolveReportWithActions).toHaveBeenCalledWith(
        'server-1',
        7,
        expect.objectContaining({status: 'resolved'}),
      ),
    );
    await waitFor(() =>
      expect(screen.queryByTestId('report-7')).not.toBeOnTheScreen(),
    );
    expect(screen.getByTestId('report-8')).toBeOnTheScreen();
  });

  it('muestra el estado vacío cuando no hay reportes', async () => {
    await renderContent([]);

    expect(screen.getByText('No hay reportes pendientes.')).toBeOnTheScreen();
  });

  it('envía el borrado también al elegir borrar y silenciar', async () => {
    const repository = await renderContent(reports);

    await fireEvent.press(
      screen.getByTestId('report-group-resolve-message-m1'),
    );
    await fireEvent.press(
      screen.getByTestId('report-action-delete_message_and_mute'),
    );
    await fireEvent.press(screen.getByTestId('report-channelid-submit'));

    await waitFor(() =>
      expect(repository.resolveReportWithActions).toHaveBeenCalledWith(
        'server-1',
        7,
        expect.objectContaining({
          deleteMessage: true,
          messageId: 'm1',
          channelId: 'channel-1',
          muteUser: true,
        }),
      ),
    );
  });

  it('no informa éxito ni retira el reporte si el backend no confirma el borrado', async () => {
    const repository = await renderContent(reports);
    (repository.resolveReportWithActions as jest.Mock).mockRejectedValueOnce(
      new Error('messaging unavailable'),
    );

    await fireEvent.press(
      screen.getByTestId('report-group-resolve-message-m1'),
    );
    await fireEvent.press(screen.getByTestId('report-action-delete_message'));
    await fireEvent.press(screen.getByTestId('report-channelid-submit'));

    await waitFor(() =>
      expect(
        screen.getByTestId('reports-delete-confirm-error'),
      ).toBeOnTheScreen(),
    );
    expect(screen.getByTestId('report-channelid-modal')).toBeOnTheScreen();
    expect(screen.getByTestId('report-7')).toBeOnTheScreen();
    expect(
      screen.queryByTestId('reports-delete-confirm-success'),
    ).not.toBeOnTheScreen();
  });
});
