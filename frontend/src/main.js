import { createApp } from "vue";
import { createRouter, createWebHashHistory } from "vue-router";
import ElementPlus, { ElMessage } from "element-plus";
import zhCn from "element-plus/es/locale/lang/zh-cn";
import "element-plus/dist/index.css";
import LoginView from "./LoginView.vue";
import { http, live } from "./orders";
import { session, clearSession, rolePath, workspacePaths } from "./session";
import { v2, authPath, explain } from "./v2";
import V2Workspace from "./V2Workspace.vue";
import FacilityView from "./FacilityView.vue";
import WorkerView from "./WorkerView.vue";
import AccountView from "./AccountView.vue";
import ManagementView from "./ManagementView.vue";
import App from "./App.vue";
import AnnouncementView from "./AnnouncementView.vue";
import "./showcase.css";
import "./blue-theme.css";
import Workspace from "./RepairWorkspace.vue";

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: "/announcements", component: AnnouncementView },
    { path: "/announcements/manage", component: AnnouncementView },
    {
      path: "/workflow",
      component: V2Workspace,
      props: { role: "admin", workflow: true },
    },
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
  if (sessionStorage.getItem("dorm-repair-token")) {
    try {
      session.user = (await http.get(authPath + "/me")).data;
    } catch (failure) {
      if (failure.response?.status === 401) {
        clearSession();
        return {path:"/login",query:{reason:"expired"}};
      }
      ElMessage.error(explain(failure));
      return false;
    }
  }
  if (!session.user) return {path:"/login",query:to.path==="/facilities"&&to.query.scan?{redirect:to.fullPath}:{}};
  return to.path === rolePath() ||
    (v2 && (to.path === "/account" || workspacePaths().includes(to.path)))
    ? true
    : rolePath();
});

http.interceptors.response.use(undefined, (error) => {
  if (
    error.response?.status === 401 &&
    error.config?.url !== authPath + "/login" &&
    (!error.config?.headers?.Authorization || error.config.headers.Authorization === "Bearer " + sessionStorage.getItem("dorm-repair-token"))
  ) {
    clearSession();
    if(router.currentRoute.value.path!=="/login") ElMessage.warning("登录已过期或账号权限已变更，请重新登录。");
    void router.replace({path:"/login",query:{reason:"expired"}});
  }
  return Promise.reject(error);
});

createApp(App).use(router).use(ElementPlus, { locale: zhCn }).mount("#app");
