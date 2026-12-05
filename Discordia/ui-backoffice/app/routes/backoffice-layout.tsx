import { Form, NavLink, Outlet, redirect, useNavigation } from "react-router";

import { restoreSession } from "~/lib/api.client";
import { isStaff, sessionUsername } from "~/lib/session.client";

import type { Route } from "./+types/backoffice-layout";

const menuItems = [
  { label: "Usuarios", to: "/users" },
  { label: "Servidores", to: "/servers" },
];

export async function clientLoader() {
  const session = await restoreSession();
  if (!session || !isStaff(session.accessToken)) throw redirect("/login");
  return { username: sessionUsername(session.accessToken) };
}

export default function BackofficeLayout({ loaderData }: Route.ComponentProps) {
  const routeNavigation = useNavigation();
  return (
    <div className="min-h-screen bg-slate-950 lg:grid lg:grid-cols-[240px_1fr]">
      <aside className="border-b border-slate-800 bg-slate-900/80 px-5 py-5 lg:min-h-screen lg:border-b-0 lg:border-r">
        <div className="flex items-center justify-between lg:block">
          <div>
            <p className="text-lg font-bold">Discordia</p>
            <p className="mt-0.5 text-xs font-semibold uppercase tracking-[0.2em] text-violet-400">
              Backoffice
            </p>
          </div>
          <nav aria-label="Navegación principal" className="flex gap-2 lg:mt-10 lg:flex-col">
            {menuItems.map((item) => (
              <NavLink
                className={({ isActive }) =>
                  `rounded-lg px-3 py-2 text-sm font-medium transition ${
                    isActive
                      ? "bg-violet-500/15 text-violet-300"
                      : "text-slate-400 hover:bg-slate-800 hover:text-slate-100"
                  }`
                }
                key={item.to}
                to={item.to}
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
        </div>
        <div className="mt-8 hidden border-t border-slate-800 pt-5 lg:block">
          <p className="text-sm font-medium">{loaderData.username}</p>
          <p className="mt-1 text-xs text-slate-500">Acceso restringido</p>
          <Form action="/logout" method="post">
            <button className="mt-4 inline-flex text-sm text-slate-400 hover:text-white" type="submit">
              Cerrar sesión
            </button>
          </Form>
        </div>
      </aside>
      <main className="min-w-0 p-5 sm:p-8 lg:p-10">
        {routeNavigation.location ? (
          <div className="fixed inset-x-0 top-0 h-0.5 animate-pulse bg-violet-400" />
        ) : null}
        <Outlet />
      </main>
    </div>
  );
}
