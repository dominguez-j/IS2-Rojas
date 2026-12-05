export type AccountStatus = "ACTIVE" | "SUSPENDED";

export function StatusBadge({ status }: { status: AccountStatus }) {
  const active = status === "ACTIVE";

  return (
    <span
      className={`inline-flex rounded-full px-2.5 py-1 text-xs font-semibold ${
        active ? "bg-emerald-400/10 text-emerald-300" : "bg-rose-400/10 text-rose-300"
      }`}
    >
      {active ? "Activo" : "Suspendido"}
    </span>
  );
}
