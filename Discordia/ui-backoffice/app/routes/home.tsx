import { redirect } from "react-router";

export function clientLoader() {
  throw redirect("/users");
}

export default function Home() {
  return null;
}
