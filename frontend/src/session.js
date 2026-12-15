import { modules } from "./management";
import { v2 } from "./v2";
import { reactive } from "vue";

export const session = reactive({ user: null });
const routes = [
  ["/announcements", ["announcement:read"]],
  ["/announcements/manage", ["announcement:manage"]],
  ["/workflow",["legacy:admin"]],
  ["/dispatch", ["legacy:admin"]],
  ["/schedule", ["legacy:admin", "legacy:repairer"]],
  ["/facilities", ["facility:read"]],
  ["/resources", ["legacy:admin", "legacy:repairer"]],
  ["/admin", ["legacy:admin"]],
  ["/repairer", ["legacy:repairer"]],
  ["/student", ["draft:own", "legacy:student"]],
];

export function workspacePaths() {
  const permissions = session.user?.permissions || [];
  return [
    ...routes,
    ...modules.map((m) => ["/manage/" + m.key, [m.permission]]),
  ]
    .filter(([, codes]) => codes.some((code) => permissions.includes(code)))
    .map(([path]) => path);
}

export function rolePath() {
  if (!v2) return "/" + session.user.role.toLowerCase();
  return (
    workspacePaths().find((p) =>
      ["/admin", "/student", "/repairer"].includes(p),
    ) ||
    workspacePaths()[0] ||
    "/account"
  );
}

export function clearSession() {
  sessionStorage.removeItem("dorm-repair-token");
  session.user = null;
}
