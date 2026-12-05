import { Form, Link, redirect, useNavigation } from "react-router";

import { ApiError, apiRequest } from "~/lib/api.client";

import type { Route } from "./+types/servers";

type AdminServer = {
  serverId: string;
  name: string;
  ownerUsername: string;
  memberCount: number;
  createdAt: string;
};

type AdminServerPage = {
  content: AdminServer[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export function meta() {
  return [{ title: "Servidores | Discordia Backoffice" }];
}

export async function clientLoader({ request }: Route.ClientLoaderArgs) {
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["query", "page", "size"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  try {
    return {
      servers: await apiRequest<AdminServerPage>(`/api/v1/admin/servers?${params}`),
      query: url.searchParams.get("query") ?? "",
    };
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) throw redirect("/login");
    if (error instanceof ApiError) throw new Response(error.message, { status: error.status });
    throw new Response("No pudimos conectar con Discordia.", { status: 503 });
  }
}

export async function clientAction({ request }: Route.ClientActionArgs) {
  const formData = await request.formData();
  const serverId = String(formData.get("serverId") ?? "");
  if (!serverId) {
    return { ok: false, message: "El servidor indicado no es válido." };
  }

  try {
    await apiRequest(`/api/v1/admin/servers/${encodeURIComponent(serverId)}`, {
      method: "DELETE",
    });
    return { ok: true, message: "El servidor fue eliminado permanentemente." };
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) throw redirect("/login");
    return {
      ok: false,
      message: error instanceof ApiError ? error.message : "No pudimos eliminar el servidor.",
    };
  }
}

export default function Servers({ loaderData, actionData }: Route.ComponentProps) {
  const { servers, query } = loaderData;
  const navigation = useNavigation();
  const deletingServerId =
    navigation.state === "submitting" ? String(navigation.formData?.get("serverId") ?? "") : "";

  return (
    <section>
      <header>
        <p className="text-sm font-semibold text-violet-400">Administración</p>
        <h1 className="mt-1 text-3xl font-semibold">Servidores</h1>
        <p className="mt-2 text-slate-400">Consultá las comunidades existentes en Discordia.</p>
      </header>

      {actionData ? (
        <p
          className={`mt-6 rounded-xl border px-4 py-3 text-sm ${
            actionData.ok
              ? "border-emerald-400/30 bg-emerald-400/10 text-emerald-200"
              : "border-rose-400/30 bg-rose-400/10 text-rose-200"
          }`}
          role={actionData.ok ? "status" : "alert"}
        >
          {actionData.message}
        </p>
      ) : null}

      <Form className="mt-8 flex gap-3 rounded-2xl border border-slate-800 bg-slate-900/60 p-4" method="get">
        <label className="min-w-0 flex-1">
          <span className="sr-only">Buscar servidor por nombre</span>
          <input
            className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-sm placeholder:text-slate-600"
            defaultValue={query}
            name="query"
            placeholder="Buscar servidor por nombre"
          />
        </label>
        <button className="rounded-lg bg-violet-500 px-5 py-2.5 text-sm font-semibold hover:bg-violet-400" type="submit">
          Buscar
        </button>
      </Form>

      <div className="mt-5 overflow-hidden rounded-2xl border border-slate-800 bg-slate-900/60">
        {servers.content.length === 0 ? (
          <p className="px-5 py-14 text-center text-slate-400">No encontramos servidores con ese nombre.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 bg-slate-900 text-xs uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-4 font-semibold">Servidor</th>
                  <th className="px-5 py-4 font-semibold">Propietario</th>
                  <th className="px-5 py-4 font-semibold">Miembros</th>
                  <th className="px-5 py-4 font-semibold">Creación</th>
                  <th className="px-5 py-4 text-right font-semibold">Acción</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800">
                {servers.content.map((server) => (
                  <tr className="hover:bg-slate-800/40" key={server.serverId}>
                    <td className="px-5 py-4 font-medium text-slate-100">{server.name}</td>
                    <td className="px-5 py-4 text-slate-400">{server.ownerUsername}</td>
                    <td className="px-5 py-4 text-slate-400">{server.memberCount.toLocaleString("es-AR")}</td>
                    <td className="px-5 py-4 text-slate-400">{formatDate(server.createdAt)}</td>
                    <td className="px-5 py-4 text-right">
                      <Link
                        className="mr-2 inline-flex rounded-lg border border-violet-400/30 px-3 py-2 text-xs font-semibold text-violet-300 hover:bg-violet-400/10"
                        to={`/servers/${server.serverId}/investigation`}
                      >
                        Expediente
                      </Link>
                      <Form
                        className="inline"
                        method="post"
                        onSubmit={(event) => {
                          if (
                            !window.confirm(
                              `¿Confirmás eliminar permanentemente el servidor “${server.name}”? Esta acción no se puede deshacer.`,
                            )
                          ) {
                            event.preventDefault();
                          }
                        }}
                      >
                        <input name="serverId" type="hidden" value={server.serverId} />
                        <button
                          className="rounded-lg border border-rose-400/30 px-3 py-2 text-xs font-semibold text-rose-300 hover:bg-rose-400/10 disabled:cursor-wait disabled:opacity-50"
                          disabled={Boolean(deletingServerId)}
                          type="submit"
                        >
                          {deletingServerId === server.serverId ? "Eliminando…" : "Eliminar"}
                        </button>
                      </Form>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="flex items-center justify-between border-t border-slate-800 px-5 py-4 text-sm text-slate-500">
          <span>{servers.totalElements} servidores</span>
          <div className="flex gap-2">
            {servers.page > 0 ? <Link className="rounded border border-slate-700 px-3 py-1.5 hover:text-white" to={pageUrl(query, servers.page - 1)}>Anterior</Link> : null}
            {servers.page + 1 < servers.totalPages ? <Link className="rounded border border-slate-700 px-3 py-1.5 hover:text-white" to={pageUrl(query, servers.page + 1)}>Siguiente</Link> : null}
          </div>
        </div>
      </div>
    </section>
  );
}

function pageUrl(query: string, page: number) {
  const params = new URLSearchParams({ page: String(page) });
  if (query) params.set("query", query);
  return `?${params}`;
}

function formatDate(value: string) {
  return new Intl.DateTimeFormat("es-AR", { dateStyle: "medium" }).format(new Date(value));
}
