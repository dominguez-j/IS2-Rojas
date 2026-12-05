import { Link, redirect } from "react-router";

import {
  ActionsPanel,
  ActivityPanel,
  Panel,
  ReportsPanel,
  formatDateTime,
  type InvestigationActivity,
  type InvestigationReport,
} from "~/components/investigation";
import { ApiError, apiRequest } from "~/lib/api.client";

import type { Route } from "./+types/server-investigation";

type ServerContext = {
  serverId: string;
  name: string;
  description: string | null;
  ownerUsername: string;
  memberCount: number;
  createdAt: string;
  channelIds: string[];
  reports: InvestigationReport[];
};

export function meta({ loaderData }: Route.MetaArgs) {
  return [{ title: `${loaderData?.server.name ?? "Servidor"} | Expediente` }];
}

export async function clientLoader({ params }: Route.ClientLoaderArgs) {
  try {
    const server = await apiRequest<ServerContext>(
      `/api/v1/admin/servers/${encodeURIComponent(params.serverId)}/investigation`,
    );
    let activity: InvestigationActivity | null = {
      totalMessages: 0,
      lastMessageAt: null,
      recent: [],
    };
    if (server.channelIds.length) {
      const query = new URLSearchParams();
      for (const channelId of server.channelIds) query.append("channelId", channelId);
      try {
        activity = await apiRequest<InvestigationActivity>(
          `/api/v1/admin/messages/activity?${query}`,
        );
      } catch {
        activity = null;
      }
    }
    return { server, activity };
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) throw redirect("/login");
    if (error instanceof ApiError) throw new Response(error.message, { status: error.status });
    throw new Response("No pudimos conectar con Discordia.", { status: 503 });
  }
}

export default function ServerInvestigation({ loaderData }: Route.ComponentProps) {
  const { server, activity } = loaderData;
  return (
    <section>
      <Link className="text-sm text-violet-300 hover:text-violet-200" to="/servers">
        ← Volver a servidores
      </Link>
      <header className="mt-5">
        <p className="text-sm font-semibold text-violet-400">Expediente de servidor</p>
        <h1 className="mt-1 text-3xl font-semibold">{server.name}</h1>
        <p className="mt-2 max-w-3xl text-slate-400">
          {server.description || "Este servidor no tiene descripción."}
        </p>
      </header>

      <div className="mt-8 grid gap-5 lg:grid-cols-3">
        <Panel title="Datos del servidor">
          <dl className="space-y-3 text-sm">
            <div><dt className="text-slate-500">Creación</dt><dd>{formatDateTime(server.createdAt)}</dd></div>
            <div><dt className="text-slate-500">Propietario</dt><dd>{server.ownerUsername}</dd></div>
          </dl>
        </Panel>
        <Panel title="Comunidad">
          <p className="text-3xl font-semibold">{server.memberCount.toLocaleString("es-AR")}</p>
          <p className="mt-1 text-sm text-slate-500">miembros</p>
          <p className="mt-4 text-sm text-slate-300">{server.channelIds.length} canales activos</p>
        </Panel>
        <ActivityPanel activity={activity} />
      </div>

      <div className="mt-5 grid gap-5 xl:grid-cols-2">
        <ReportsPanel reports={server.reports} />
        <ActionsPanel reports={server.reports} />
      </div>
    </section>
  );
}
