import { index, layout, route, type RouteConfig } from "@react-router/dev/routes";

export default [
  index("routes/home.tsx"),
  route("login", "routes/login.tsx"),
  route("logout", "routes/logout.tsx"),
  layout("routes/backoffice-layout.tsx", [
    route("users", "routes/users.tsx"),
    route("users/:username/investigation", "routes/user-investigation.tsx"),
    route("servers", "routes/servers.tsx"),
    route("servers/:serverId/investigation", "routes/server-investigation.tsx"),
  ]),
] satisfies RouteConfig;
