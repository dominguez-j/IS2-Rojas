import { Form, Link, redirect, useFetcher } from "react-router";

import { StatusBadge, type AccountStatus } from "~/components/status-badge";
import { ApiError, apiRequest } from "~/lib/api.client";

import type { Route } from "./+types/users";

type AdminUser = {
  username: string;
  email: string;
  status: AccountStatus;
  role: "USER" | "STAFF";
  createdAt: string;
};

type AdminUserPage = {
  content: AdminUser[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export function meta() {
  return [{ title: "Usuarios | Discordia Backoffice" }];
}

export async function clientLoader({ request }: Route.ClientLoaderArgs) {
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["query", "status", "page", "size"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  try {
    const users = await apiRequest<AdminUserPage>(`/api/v1/admin/users?${params}`);
    return {
      users,
      filters: {
        query: url.searchParams.get("query") ?? "",
        status: url.searchParams.get("status") ?? "",
      },
    };
  } catch (error) {
    handleRouteError(error);
  }
}

export async function clientAction({ request }: Route.ClientActionArgs) {
  const formData = await request.formData();
  const username = String(formData.get("username") ?? "");
  const intent = String(formData.get("intent") ?? "");
  if (!username || !["suspend", "reactivate"].includes(intent)) {
    return { ok: false, error: "La acción solicitada no es válida." };
  }
  try {
    await apiRequest(`/api/v1/admin/users/${encodeURIComponent(username)}/suspension`, {
      method: intent === "suspend" ? "POST" : "DELETE",
    });
    return { ok: true, error: null };
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) throw redirect("/login");
    return {
      ok: false,
      error: error instanceof ApiError ? error.message : "No pudimos actualizar la cuenta.",
    };
  }
}

export default function Users({ loaderData }: Route.ComponentProps) {
  const { users, filters } = loaderData;

  return (
    <section>
      <header>
        <p className="text-sm font-semibold text-violet-400">Administración</p>
        <h1 className="mt-1 text-3xl font-semibold">Usuarios</h1>
        <p className="mt-2 text-slate-400">Buscá cuentas y administrá su acceso a la plataforma.</p>
      </header>

      <Form className="mt-8 grid gap-3 rounded-2xl border border-slate-800 bg-slate-900/60 p-4 sm:grid-cols-[1fr_190px_auto]" method="get">
        <label>
          <span className="sr-only">Buscar por email o username</span>
          <input
            className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-sm placeholder:text-slate-600"
            defaultValue={filters.query}
            name="query"
            placeholder="Buscar por email o username"
          />
        </label>
        <label>
          <span className="sr-only">Filtrar por estado</span>
          <select className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-sm" defaultValue={filters.status} name="status">
            <option value="">Todos los estados</option>
            <option value="ACTIVE">Activos</option>
            <option value="SUSPENDED">Suspendidos</option>
          </select>
        </label>
        <button className="rounded-lg bg-violet-500 px-5 py-2.5 text-sm font-semibold hover:bg-violet-400" type="submit">
          Buscar
        </button>
      </Form>

      <div className="mt-5 overflow-hidden rounded-2xl border border-slate-800 bg-slate-900/60">
        {users.content.length === 0 ? (
          <EmptyState message="No encontramos usuarios con esos filtros." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 bg-slate-900 text-xs uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-4 font-semibold">Usuario</th>
                  <th className="px-5 py-4 font-semibold">Registro</th>
                  <th className="px-5 py-4 font-semibold">Estado</th>
                  <th className="px-5 py-4 text-right font-semibold">Acción</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800">
                {users.content.map((user) => <UserRow key={user.username} user={user} />)}
              </tbody>
            </table>
          </div>
        )}
        <Pagination filters={filters} page={users.page} totalElements={users.totalElements} totalPages={users.totalPages} />
      </div>
    </section>
  );
}

function UserRow({ user }: { user: AdminUser }) {
  const fetcher = useFetcher<typeof clientAction>();
  const busy = fetcher.state !== "idle";
  const suspended = user.status === "SUSPENDED";

  return (
    <tr className="hover:bg-slate-800/40">
      <td className="px-5 py-4">
        <p className="font-medium text-slate-100">
          {user.username}
          {user.role === "STAFF" ? <span className="ml-2 text-xs text-violet-300">staff</span> : null}
        </p>
        <p className="mt-0.5 text-slate-500">{user.email}</p>
        {fetcher.data?.error ? <p className="mt-2 text-xs text-rose-300" role="alert">{fetcher.data.error}</p> : null}
      </td>
      <td className="px-5 py-4 text-slate-400">{formatDate(user.createdAt)}</td>
      <td className="px-5 py-4"><StatusBadge status={user.status} /></td>
      <td className="px-5 py-4 text-right">
        <Link
          className="mr-2 inline-flex rounded-lg border border-violet-400/30 px-3 py-2 text-xs font-semibold text-violet-300 hover:bg-violet-400/10"
          to={`/users/${encodeURIComponent(user.username)}/investigation`}
        >
          Expediente
        </Link>
        <fetcher.Form
          className="inline"
          method="post"
          onSubmit={(event) => {
            const action = suspended ? "reactivar" : "suspender";
            if (!window.confirm(`¿Confirmás ${action} a ${user.username}?`)) event.preventDefault();
          }}
        >
          <input name="username" type="hidden" value={user.username} />
          <button
            className={`rounded-lg border px-3 py-2 text-xs font-semibold disabled:cursor-wait disabled:opacity-50 ${
              suspended
                ? "border-emerald-400/30 text-emerald-300 hover:bg-emerald-400/10"
                : "border-rose-400/30 text-rose-300 hover:bg-rose-400/10"
            }`}
            disabled={busy}
            name="intent"
            type="submit"
            value={suspended ? "reactivate" : "suspend"}
          >
            {busy ? "Procesando…" : suspended ? "Reactivar" : "Suspender"}
          </button>
        </fetcher.Form>
      </td>
    </tr>
  );
}

function Pagination({ filters, page, totalElements, totalPages }: { filters: { query: string; status: string }; page: number; totalElements: number; totalPages: number }) {
  return (
    <div className="flex items-center justify-between border-t border-slate-800 px-5 py-4 text-sm text-slate-500">
      <span>{totalElements} usuarios</span>
      <div className="flex gap-2">
        {page > 0 ? <Link className="rounded border border-slate-700 px-3 py-1.5 hover:text-white" to={userPageUrl(filters, page - 1)}>Anterior</Link> : null}
        {page + 1 < totalPages ? <Link className="rounded border border-slate-700 px-3 py-1.5 hover:text-white" to={userPageUrl(filters, page + 1)}>Siguiente</Link> : null}
      </div>
    </div>
  );
}

function userPageUrl(filters: { query: string; status: string }, page: number) {
  const params = new URLSearchParams({ page: String(page) });
  if (filters.query) params.set("query", filters.query);
  if (filters.status) params.set("status", filters.status);
  return `?${params}`;
}

function EmptyState({ message }: { message: string }) {
  return <p className="px-5 py-14 text-center text-slate-400">{message}</p>;
}

function formatDate(value: string) {
  return new Intl.DateTimeFormat("es-AR", { dateStyle: "medium" }).format(new Date(value));
}

function handleRouteError(error: unknown): never {
  if (error instanceof ApiError && error.status === 401) throw redirect("/login");
  if (error instanceof ApiError) throw new Response(error.message, { status: error.status });
  throw new Response("No pudimos conectar con Discordia.", { status: 503 });
}
