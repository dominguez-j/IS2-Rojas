import { redirect } from "react-router";

import { logout } from "~/lib/api.client";

export async function clientAction() {
  await logout();
  throw redirect("/login");
}

export function clientLoader() {
  throw redirect("/login");
}

export default function Logout() {
  return null;
}
