import { Link, redirect } from "react-router";

import {
  ActionsPanel,
  ActivityPanel,
  Empty,
  Panel,
  ReportsPanel,
  Unavailable,
  formatDateTime,
  type InvestigationActivity,
  type InvestigationReport,
} from "~/components/investigation";
import { StatusBadge, type AccountStatus } from "~/components/status-badge";
import { ApiError, apiRequest } from "~/lib/api.client";

import type { Route } from "./+types/user-investigation";

type Account = {
  username: string;
  email: string;
  status: AccountStatus;
  role: "USER" | "STAFF";
  createdAt: string;
};

type UserContext = {
  username: string;
  servers: Array<{ serverId: string; name: string; ownerUsername: string; joinedAt: string }>;
  reports: InvestigationReport[];
};

export function meta({ loaderData }: Route.MetaArgs) {
  return [{ title: `${loaderData?.account.username ?? "Usuario"} | Expediente` }];
}

export async function clientLoader({ params }: Route.ClientLoaderArgs) {
  try {
    const username = params.username;
    const account = await apiRequest<Account>(`/api/v1/admin/users/${encodeURIComponent(username)}`);
    const [contextResult, activityResult] = await Promise.allSettled([
      apiRequest<UserContext>(
        `/api/v1/admin/servers/investigations/users/${encodeURIComponent(username)}`,
      ),
      apiRequest<InvestigationActivity>(
        `/api/v1/admin/messages/activity?username=${encodeURIComponent(username)}`,
      ),
    ]);
    return {
      account,
      context: contextResult.status === "fulfilled" ? contextResult.value : null,
      activity: activityResult.status === "fulfilled" ? activityResult.value : null,
    };
  } catch (error) {
    handleRouteError(error);
  }
}

export default function UserInvestigation({ loaderData }: Route.ComponentProps) {
  const { account, context, activity } = loaderData;
  const reports = context?.reports ?? [];
  return (
    <section>
      <Link className="text-sm text-violet-300 hover:text-violet-200" to="/users">
        ← Volver a usuarios
      </Link>
      <header className="mt-5 flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-sm font-semibold text-violet-400">Expediente de usuario</p>
          <h1 className="mt-1 text-3xl font-semibold">{account.username}</h1>
          <p className="mt-2 text-slate-400">{account.email}</p>
        </div>
        <StatusBadge status={account.status} />
      </header>

      <div className="mt-8 grid gap-5 lg:grid-cols-3">
        <Panel title="Cuenta">
          <dl className="space-y-3 text-sm">
            <div><dt className="text-slate-500">Alta</dt><dd>{formatDateTime(account.createdAt)}</dd></div>
            <div><dt className="text-slate-500">Rol global</dt><dd>{account.role}</dd></div>
          </dl>
        </Panel>
        <Panel title="Servidores" count={context?.servers.length}>
          {context ? (
            context.servers.length ? (
              <ul className="space-y-3">
                {context.servers.map((server) => (
                  <li key={server.serverId}>
                    <Link className="text-sm text-violet-300 hover:text-violet-200" to={`/servers/${server.serverId}/investigation`}>
                      {server.name}
                    </Link>
                    <p className="text-xs text-slate-500">Desde {formatDateTime(server.joinedAt)}</p>
                  </li>
                ))}
              </ul>
            ) : <Empty text="No pertenece a servidores activos." />
          ) : <Unavailable />}
        </Panel>
        <ActivityPanel activity={activity} />
      </div>

      <div className="mt-5 grid gap-5 xl:grid-cols-2">
        {context ? <ReportsPanel reports={reports} /> : <Panel title="Reportes recibidos"><Unavailable /></Panel>}
        {context ? <ActionsPanel reports={reports} /> : <Panel title="Acciones de moderación"><Unavailable /></Panel>}
      </div>
    </section>
  );
}

function handleRouteError(error: unknown): never {
  if (error instanceof ApiError && error.status === 401) throw redirect("/login");
  if (error instanceof ApiError) throw new Response(error.message, { status: error.status });
  throw new Response("No pudimos conectar con Discordia.", { status: 503 });
}
