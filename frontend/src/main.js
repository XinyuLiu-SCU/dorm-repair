import { createApp } from "vue";
import { createRouter, createWebHashHistory } from "vue-router";
import ElementPlus from "element-plus";
import zhCn from "element-plus/es/locale/lang/zh-cn";
import "element-plus/dist/index.css";
import LoginView from "./LoginView.vue";
import { http, live } from "./orders";
import { session, clearSession, rolePath, workspacePaths } from "./session";
import { v2, authPath } from "./v2";
import V2Workspace from "./V2Workspace.vue";
import FacilityView from "./FacilityView.vue";
import WorkerView from "./WorkerView.vue";
import AccountView from "./AccountView.vue";
import ManagementView from "./ManagementView.vue";
import App from "./App.vue";
import Workspace from "./RepairWorkspace.vue";

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    {
      path: "/dispatch",
      component: V2Workspace,
      props: { role: "admin", dispatch: true },
    },
    { path: "/schedule", component: WorkerView },
    { path: "/facilities", component: FacilityView },
    { path: "/resources", component: WorkerView },
    { path: "/manage/:module", component: ManagementView },
    { path: "/", redirect: live ? "/login" : "/student" },
    { path: "/login", component: LoginView },
    { path: "/account", component: AccountView },
    ...["student", "admin", "repairer"].map((role) => ({
      path: "/" + role,
      component: v2 ? V2Workspace : Workspace,
      props: { role },
    })),
  ],
});

router.beforeEach(async (to) => {
  if (!live)
    return ["/student", "/admin", "/repairer"].includes(to.path)
      ? true
      : "/student";
  if (to.path === "/login") return session.user ? rolePath() : true;
  if (!session.user && sessionStorage.getItem("dorm-repair-token")) {
    try {
      session.user = (await http.get(authPath + "/me")).data;
    } catch {
      clearSession();
    }
  }
  if (!session.user) return "/login";
  return to.path === rolePath() ||
    (v2 && (to.path === "/account" || workspacePaths().includes(to.path)))
    ? true
    : rolePath();
});

http.interceptors.response.use(undefined, (error) => {
  if (
    error.response?.status === 401 &&
    error.config?.url !== authPath + "/login"
  ) {
    clearSession();
    void router.replace("/login");
  }
  return Promise.reject(error);
});

createApp(App).use(router).use(ElementPlus, { locale: zhCn }).mount("#app");
