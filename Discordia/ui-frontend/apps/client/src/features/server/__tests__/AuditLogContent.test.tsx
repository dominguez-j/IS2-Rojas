import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {ModerationAuditEntry} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {
  AuditLogContent,
  describeEntry,
} from '../view/components/AuditLogContent';
import {AUDIT_LOG_PAGE_SIZE} from '../viewmodel/useAuditLogViewModel';

const createdAt = '2026-10-06T12:00:00Z';

function entry(
  overrides: Partial<ModerationAuditEntry> &
    Pick<ModerationAuditEntry, 'id' | 'action'>,
): ModerationAuditEntry {
  return {
    actor: 'mateo',
    target: null,
    roleName: null,
    createdAt,
    reason: null,
    reportId: null,
    channelId: null,
    categoryId: null,
    messageId: null,
    oldName: null,
    newName: null,
    oldDescription: null,
    newDescription: null,
    oldDefaultRoleId: null,
    newDefaultRoleId: null,
    wordsCount: null,
    reportStatus: null,
    actionsTaken: null,
    targetUsername: null,
    ...overrides,
  };
}

const entries: ModerationAuditEntry[] = [
  entry({id: 5, action: 'mute', target: 'nico'}),
  entry({
    id: 4,
    action: 'role_assigned',
    target: 'nico',
    roleName: 'Moderador',
  }),
  entry({id: 3, action: 'role_created', actor: 'ana', roleName: 'Moderador'}),
];

function repositoryMock(list: ModerationAuditEntry[]): ServerRepository {
  return {
    listAuditLog: jest.fn().mockResolvedValue(list),
  } as unknown as ServerRepository;
}

async function renderContent(list: ModerationAuditEntry[] = []) {
  const repository = repositoryMock(list);
  await render(
    <ToastProvider>
      <AuditLogContent
        serverId="server-1"
        repository={repository}
        testID="settings-audit-log-content"
      />
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('settings-audit-log-content')).toBeOnTheScreen(),
  );
  return repository;
}

describe('AuditLogContent (ajustes → registro de auditoría)', () => {
  it('describe las sanciones y las acciones sobre roles', async () => {
    await renderContent(entries);

    expect(screen.getByTestId('audit-entry-5')).toBeOnTheScreen();
    expect(screen.getByText('@mateo silenció a @nico')).toBeOnTheScreen();
    expect(
      screen.getByText('@mateo asignó el rol "Moderador" a @nico'),
    ).toBeOnTheScreen();
    expect(screen.getByText('@ana creó el rol "Moderador"')).toBeOnTheScreen();
  });

  it('muestra un ícono por entrada según la acción', async () => {
    await renderContent(entries);

    expect(screen.getByTestId('audit-entry-icon-5')).toBeOnTheScreen();
    expect(screen.getByTestId('audit-entry-icon-4')).toBeOnTheScreen();
    expect(screen.getByTestId('audit-entry-icon-3')).toBeOnTheScreen();
  });

  it('no ofrece cargar más si la primera página vino incompleta', async () => {
    await renderContent(entries);

    expect(screen.queryByTestId('audit-log-load-more')).toBeNull();
  });

  it('carga la página siguiente al tocar "Cargar más"', async () => {
    const firstPage = Array.from({length: AUDIT_LOG_PAGE_SIZE}, (_, index) =>
      entry({id: 1000 - index, action: 'mute', target: 'nico'}),
    );
    const olderEntry = entry({id: 1, action: 'kick', target: 'lucia'});
    const repository = {
      listAuditLog: jest
        .fn()
        .mockResolvedValueOnce(firstPage)
        .mockResolvedValueOnce([olderEntry]),
    } as unknown as ServerRepository;
    await render(
      <ToastProvider>
        <AuditLogContent serverId="server-1" repository={repository} />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(screen.getByTestId('audit-log-load-more')).toBeOnTheScreen(),
    );
    await fireEvent.press(screen.getByTestId('audit-log-load-more'));

    await waitFor(() =>
      expect(screen.getByTestId('audit-entry-1')).toBeOnTheScreen(),
    );
    expect(repository.listAuditLog).toHaveBeenLastCalledWith('server-1', {
      before: 1000 - AUDIT_LOG_PAGE_SIZE + 1,
      limit: AUDIT_LOG_PAGE_SIZE,
    });
    expect(screen.queryByTestId('audit-log-load-more')).toBeNull();
  });

  it('muestra el estado vacío cuando no hay acciones', async () => {
    await renderContent([]);

    expect(screen.getByText('No hay acciones registradas.')).toBeOnTheScreen();
  });

  it('describe acciones de canales, reportes y palabras prohibidas', () => {
    expect(
      describeEntry(
        entry({
          id: 10,
          action: 'channel_created',
          target: 'general',
          channelId: '00000000-0000-0000-0000-000000000702',
        }),
      ),
    ).toBe('@mateo creó el canal "general"');

    expect(
      describeEntry(
        entry({
          id: 11,
          action: 'report_resolved_with_actions',
          reportId: 7,
          reportStatus: 'resolved',
          actionsTaken: 'message_deleted,ban',
        }),
      ),
    ).toBe(
      '@mateo resolvió el reporte #7 como resolved con acciones: message_deleted,ban',
    );

    expect(
      describeEntry(
        entry({id: 12, action: 'blocked_words_updated', wordsCount: 86}),
      ),
    ).toBe('@mateo actualizó las palabras prohibidas (86 palabras)');
  });

  it('describe una transferencia de propiedad con el username destino', () => {
    expect(
      describeEntry(
        entry({
          id: 13,
          action: 'ownership_transfer_requested',
          targetUsername: 'lucia',
        }),
      ),
    ).toBe('@mateo solicitó transferir la propiedad a @lucia');
  });

  it('no rompe la vista ante una acción desconocida', () => {
    const unknown = {
      ...entry({id: 14, action: 'mute'}),
      action: 'future_action',
    } as unknown as ModerationAuditEntry;

    expect(describeEntry(unknown)).toBe(
      '@mateo ejecutó la acción "future_action"',
    );
  });
});
