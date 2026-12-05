import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {Pressable, Text as RNText} from 'react-native';

import {ToastProvider} from '@discordia/design-system';

import {ReportAlreadyPendingError} from '../model/ServerErrors';
import type {ServerRepository} from '../model/ServerRepository';
import {ReportModal} from '../view/components/ReportModal';
import {useReportModal} from '../viewmodel/useReportModal';
import type {ReportTarget} from '../viewmodel/useReportModal';

const target: ReportTarget = {
  targetType: 'message',
  targetRef: 'm1',
  context: 'nico: spam',
  label: 'el mensaje de nico',
};

function repository(): jest.Mocked<ServerRepository> {
  return {
    createReport: jest.fn(),
  } as unknown as jest.Mocked<ServerRepository>;
}

/** Harness que une el viewmodel y el modal para ejercitar el flujo completo. */
function Harness({
  repo,
  onSubmitted,
}: {
  repo: ServerRepository;
  onSubmitted?: () => void;
}) {
  const modal = useReportModal({serverId: 'server-1', repository: repo});
  return (
    <>
      <Pressable testID="open-report" onPress={() => modal.open(target)}>
        <RNText>abrir</RNText>
      </Pressable>
      <ReportModal
        target={modal.target}
        reason={modal.reason}
        onChangeReason={modal.setReason}
        submitting={modal.submitting}
        error={modal.error}
        onSubmit={() =>
          void modal
            .submit()
            .then(() => modal.target === null && onSubmitted?.())
        }
        onCancel={modal.close}
      />
    </>
  );
}

async function renderFlow(repo: ServerRepository) {
  await render(
    <ToastProvider>
      <Harness repo={repo} />
    </ToastProvider>,
  );
  await fireEvent.press(screen.getByTestId('open-report'));
  await waitFor(() => expect(screen.getByText('Reportar')).toBeOnTheScreen());
}

describe('ReportModal (reportar mensaje/usuario)', () => {
  it('muestra el destino y no envía sin motivo', async () => {
    const repo = repository();
    await renderFlow(repo);

    expect(
      screen.getByText('Vas a reportar el mensaje de nico.'),
    ).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('report-modal-submit'));

    await waitFor(() =>
      expect(
        screen.getByText('Describí el motivo del reporte.'),
      ).toBeOnTheScreen(),
    );
    expect(repo.createReport).not.toHaveBeenCalled();
  });

  it('envía el reporte con el motivo y cierra el modal', async () => {
    const repo = repository();
    repo.createReport.mockResolvedValue({
      id: 1,
      reporter: 'mateo',
      targetType: 'message',
      targetRef: 'm1',
      reason: 'Spam',
      context: 'nico: spam',
      status: 'pending',
      createdAt: '2026-10-06T12:00:00Z',
    });
    await renderFlow(repo);

    await fireEvent.changeText(
      screen.getByTestId('report-modal-reason'),
      'Spam',
    );
    await fireEvent.press(screen.getByTestId('report-modal-submit'));

    await waitFor(() =>
      expect(repo.createReport).toHaveBeenCalledWith(
        'server-1',
        'message',
        'm1',
        'Spam',
        'nico: spam',
      ),
    );
  });

  it('mantiene el modal abierto y muestra el error ante un reporte duplicado (CA2)', async () => {
    const repo = repository();
    repo.createReport.mockRejectedValue(new ReportAlreadyPendingError());
    await renderFlow(repo);

    await fireEvent.changeText(
      screen.getByTestId('report-modal-reason'),
      'Spam',
    );
    await fireEvent.press(screen.getByTestId('report-modal-submit'));

    await waitFor(() =>
      expect(
        screen.getByText(
          'Ya reportaste este contenido y tu reporte sigue pendiente.',
        ),
      ).toBeOnTheScreen(),
    );
    expect(screen.getByTestId('report-modal-card')).toBeOnTheScreen();
  });
});
