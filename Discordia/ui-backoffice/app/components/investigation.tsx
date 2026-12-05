export type InvestigationReport = {
  reportId: number;
  serverId: string;
  serverName: string | null;
  reporter: string;
  targetType: string;
  targetRef: string;
  reason: string;
  context: string | null;
  status: string;
  createdAt: string;
  resolvedBy: string | null;
  resolvedAt: string | null;
  actionTaken: string | null;
  actionDetails: string | null;
};

export type InvestigationActivity = {
  totalMessages: number;
  lastMessageAt: string | null;
  recent: Array<{ channelId: string; author: string; createdAt: string }>;
};

export function ReportsPanel({ reports }: { reports: InvestigationReport[] }) {
  return (
    <Panel title="Reportes recibidos" count={reports.length}>
      {reports.length === 0 ? (
        <Empty text="No hay reportes asociados." />
      ) : (
        <div className="divide-y divide-slate-800">
          {reports.map((report) => (
            <article className="py-4 first:pt-0 last:pb-0" key={report.reportId}>
              <div className="flex flex-wrap items-center gap-2">
                <span className="rounded bg-slate-800 px-2 py-1 text-xs text-slate-300">
                  {report.status}
                </span>
                {report.serverName ? (
                  <span className="text-xs text-violet-300">{report.serverName}</span>
                ) : null}
                <time className="text-xs text-slate-500">{formatDateTime(report.createdAt)}</time>
              </div>
              <p className="mt-2 text-sm text-slate-200">{report.reason}</p>
              {report.context ? <p className="mt-1 text-xs text-slate-500">{report.context}</p> : null}
              <p className="mt-2 text-xs text-slate-500">Reportado por {report.reporter}</p>
            </article>
          ))}
        </div>
      )}
    </Panel>
  );
}

export function ActionsPanel({ reports }: { reports: InvestigationReport[] }) {
  const actions = reports.filter((report) => report.actionTaken && report.actionTaken !== "none");
  return (
    <Panel title="Acciones de moderación" count={actions.length}>
      {actions.length === 0 ? (
        <Empty text="No hay acciones de moderación registradas." />
      ) : (
        <div className="divide-y divide-slate-800">
          {actions.map((report) => (
            <article className="py-4 first:pt-0 last:pb-0" key={report.reportId}>
              <p className="text-sm font-medium text-slate-200">{actionLabel(report.actionTaken!)}</p>
              <p className="mt-1 text-xs text-slate-500">
                {report.resolvedBy ? `Por ${report.resolvedBy}` : "Resolución registrada"}
                {report.resolvedAt ? ` · ${formatDateTime(report.resolvedAt)}` : ""}
              </p>
            </article>
          ))}
        </div>
      )}
    </Panel>
  );
}

export function ActivityPanel({ activity }: { activity: InvestigationActivity | null }) {
  return (
    <Panel title="Actividad reciente">
      {activity ? (
        <>
          <p className="text-3xl font-semibold text-slate-100">
            {activity.totalMessages.toLocaleString("es-AR")}
          </p>
          <p className="mt-1 text-sm text-slate-500">mensajes vigentes en canales</p>
          <p className="mt-4 text-sm text-slate-300">
            {activity.lastMessageAt
              ? `Última actividad: ${formatDateTime(activity.lastMessageAt)}`
              : "Sin actividad registrada."}
          </p>
          {activity.recent.length ? (
            <ul className="mt-4 space-y-2 border-t border-slate-800 pt-4">
              {activity.recent.slice(0, 5).map((item, index) => (
                <li className="flex justify-between gap-3 text-xs" key={`${item.channelId}-${item.createdAt}-${index}`}>
                  <span className="truncate text-slate-300">{item.author}</span>
                  <time className="shrink-0 text-slate-500">{formatDateTime(item.createdAt)}</time>
                </li>
              ))}
            </ul>
          ) : null}
        </>
      ) : (
        <Unavailable />
      )}
    </Panel>
  );
}

export function Panel({
  title,
  count,
  children,
}: {
  title: string;
  count?: number;
  children: React.ReactNode;
}) {
  return (
    <section className="rounded-2xl border border-slate-800 bg-slate-900/60 p-5">
      <h2 className="mb-4 text-lg font-semibold">
        {title}
        {count !== undefined ? <span className="ml-2 text-sm font-normal text-slate-500">{count}</span> : null}
      </h2>
      {children}
    </section>
  );
}

export function Unavailable() {
  return <p className="text-sm text-amber-300">Esta sección no está disponible temporalmente.</p>;
}

export function Empty({ text }: { text: string }) {
  return <p className="text-sm text-slate-500">{text}</p>;
}

export function formatDateTime(value: string) {
  return new Intl.DateTimeFormat("es-AR", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

function actionLabel(action: string) {
  const labels: Record<string, string> = {
    message_deleted: "Mensaje eliminado",
    user_muted: "Usuario silenciado",
    user_banned: "Usuario expulsado y bloqueado",
    user_kicked: "Usuario expulsado",
  };
  return labels[action] ?? action;
}
