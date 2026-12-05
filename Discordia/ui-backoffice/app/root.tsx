import { isRouteErrorResponse, Links, Meta, Outlet, Scripts, ScrollRestoration } from "react-router";

import "./app.css";

export function Layout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="es">
      <head>
        <meta charSet="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1" />
        <Meta />
        <Links />
      </head>
      <body>
        {children}
        <ScrollRestoration />
        <Scripts />
      </body>
    </html>
  );
}

export default function App() {
  return <Outlet />;
}

export function HydrateFallback() {
  return (
    <main className="grid min-h-screen place-items-center bg-slate-950 text-slate-300">
      <p className="animate-pulse">Cargando Discordia Backoffice…</p>
    </main>
  );
}

export function ErrorBoundary({ error }: { error: unknown }) {
  const message = isRouteErrorResponse(error)
    ? typeof error.data === "string"
      ? error.data
      : "No pudimos completar la solicitud."
    : error instanceof Error
      ? error.message
      : "Ocurrió un error inesperado.";

  return (
    <main className="grid min-h-screen place-items-center bg-slate-950 px-6 text-slate-100">
      <section className="w-full max-w-lg rounded-2xl border border-slate-800 bg-slate-900 p-8 shadow-2xl">
        <p className="text-sm font-semibold uppercase tracking-[0.18em] text-violet-400">
          Discordia Backoffice
        </p>
        <h1 className="mt-3 text-2xl font-semibold">No pudimos mostrar esta pantalla</h1>
        <p className="mt-3 text-slate-400">{message}</p>
        <a
          className="mt-6 inline-flex rounded-lg bg-violet-500 px-4 py-2 font-semibold text-white hover:bg-violet-400"
          href="/users"
        >
          Volver a usuarios
        </a>
      </section>
    </main>
  );
}
