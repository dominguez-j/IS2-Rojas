import { Form, redirect, useNavigation } from "react-router";

import { ApiError, completeTwoFactor, login, restoreSession } from "~/lib/api.client";
import { isStaff } from "~/lib/session.client";

import type { Route } from "./+types/login";

type LoginActionData = {
  error?: string;
  challengeToken?: string;
};

export function meta() {
  return [{ title: "Ingresar | Discordia Backoffice" }];
}

export async function clientLoader() {
  const session = await restoreSession();
  if (session && isStaff(session.accessToken)) throw redirect("/users");
  return null;
}

export async function clientAction({ request }: Route.ClientActionArgs): Promise<LoginActionData> {
  const formData = await request.formData();
  const step = String(formData.get("step") ?? "password");
  if (step === "two-factor") {
    const challengeToken = String(formData.get("challengeToken") ?? "");
    const code = String(formData.get("code") ?? "").trim();
    if (!challengeToken || !code) {
      return { error: "Ingresá el código de verificación.", challengeToken };
    }
    try {
      await completeTwoFactor(challengeToken, code);
      throw redirect("/users");
    } catch (error) {
      if (error instanceof Response) throw error;
      return {
        error: error instanceof ApiError ? error.message : "No pudimos verificar el código.",
        challengeToken,
      };
    }
  }
  const identifier = String(formData.get("identifier") ?? "").trim();
  const password = String(formData.get("password") ?? "");
  if (!identifier || !password) return { error: "Completá tus credenciales." };
  try {
    const outcome = await login(identifier, password);
    if (outcome.status === "two-factor-required") {
      return { challengeToken: outcome.challengeToken };
    }
    throw redirect("/users");
  } catch (error) {
    if (error instanceof Response) throw error;
    return {
      error:
        error instanceof ApiError
          ? error.message
          : "No pudimos conectar con Discordia. Intentá nuevamente.",
    };
  }
}

export default function Login({ actionData }: Route.ComponentProps) {
  const navigation = useNavigation();
  const submitting = navigation.state === "submitting";
  return (
    <main className="grid min-h-screen lg:grid-cols-[1.1fr_0.9fr]">
      <section className="hidden flex-col justify-between bg-gradient-to-br from-violet-700 via-violet-900 to-slate-950 p-12 lg:flex">
        <div className="text-xl font-bold">Discordia</div>
        <div className="max-w-xl">
          <p className="text-sm font-semibold uppercase tracking-[0.22em] text-violet-200">
            Operaciones de plataforma
          </p>
          <h1 className="mt-5 text-5xl font-semibold leading-tight">
            Herramientas claras para decisiones responsables.
          </h1>
          <p className="mt-5 max-w-lg text-lg text-violet-100/80">
            Gestioná usuarios y servidores desde un espacio exclusivo para el staff de Discordia.
          </p>
        </div>
        <p className="text-sm text-violet-200/70">Acceso restringido y auditable.</p>
      </section>

      <section className="grid place-items-center px-6 py-12">
        <div className="w-full max-w-md">
          <p className="text-sm font-semibold uppercase tracking-[0.18em] text-violet-400 lg:hidden">
            Discordia
          </p>
          <h2 className="mt-4 text-3xl font-semibold">
            {actionData?.challengeToken ? "Verificá tu identidad" : "Ingresá al backoffice"}
          </h2>
          <p className="mt-2 text-slate-400">
            {actionData?.challengeToken
              ? "Ingresá el código de tu aplicación autenticadora o un código de recuperación."
              : "Usá tus credenciales de staff de la plataforma."}
          </p>

          <Form className="mt-8 space-y-5" method="post">
            {actionData?.error ? (
              <p className="rounded-xl border border-rose-400/30 bg-rose-400/10 px-4 py-3 text-sm text-rose-200" role="alert">
                {actionData.error}
              </p>
            ) : null}
            {actionData?.challengeToken ? (
              <>
                <input name="step" type="hidden" value="two-factor" />
                <input name="challengeToken" type="hidden" value={actionData.challengeToken} />
                <label className="block">
                  <span className="mb-2 block text-sm font-medium text-slate-200">
                    Código de verificación
                  </span>
                  <input
                    autoComplete="one-time-code"
                    autoFocus
                    className="w-full rounded-xl border border-slate-700 bg-slate-900 px-4 py-3 text-slate-100"
                    inputMode="numeric"
                    name="code"
                    required
                  />
                </label>
              </>
            ) : (
              <>
                <input name="step" type="hidden" value="password" />
                <label className="block">
                  <span className="mb-2 block text-sm font-medium text-slate-200">
                    Email o username
                  </span>
                  <input
                    autoComplete="username"
                    className="w-full rounded-xl border border-slate-700 bg-slate-900 px-4 py-3 text-slate-100 placeholder:text-slate-600"
                    name="identifier"
                    placeholder="staff@discordia.com"
                    required
                  />
                </label>
                <label className="block">
                  <span className="mb-2 block text-sm font-medium text-slate-200">Contraseña</span>
                  <input
                    autoComplete="current-password"
                    className="w-full rounded-xl border border-slate-700 bg-slate-900 px-4 py-3 text-slate-100"
                    name="password"
                    required
                    type="password"
                  />
                </label>
              </>
            )}
            <button
              className="w-full rounded-xl bg-violet-500 px-4 py-3 font-semibold text-white transition hover:bg-violet-400"
              disabled={submitting}
              type="submit"
            >
              {submitting
                ? "Verificando…"
                : actionData?.challengeToken
                  ? "Verificar código"
                  : "Ingresar"}
            </button>
          </Form>
          <p className="mt-5 text-center text-sm text-slate-500">
            El acceso se habilita fuera de esta interfaz.
          </p>
        </div>
      </section>
    </main>
  );
}
