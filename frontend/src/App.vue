<script setup>
import { session, clearSession, workspacePaths } from "./session";
import { useRoute, useRouter } from "vue-router";
import { computed } from "vue";
import { modules } from "./management";
const router = useRouter();
const route = useRoute();
const titles = {
  "/dispatch": "智能派单推荐",
  "/schedule": "预约日程",
  "/facilities": "设施查询",
  "/resources": "维修人员与排程",
  "/student": "学生服务",
  "/admin": "工单调度",
  "/repairer": "维修工作台",
  "/account": "个人中心",
  "/login": "账号登录",
};
const navGroups = computed(() => {
  const paths = workspacePaths();
  const groups = [
    {
      title: "报修与维修",
      paths: [
        "/admin",
        "/dispatch",
        "/schedule",
        "/student",
        "/repairer",
        "/resources",
        "/facilities",
        "/manage/my-residencies",
      ],
    },
    {
      title: "宿舍与设施资料",
      paths: [
        "/manage/residencies",
        "/manage/campuses",
        "/manage/buildings",
        "/manage/floors",
        "/manage/rooms",
        "/manage/categories",
        "/manage/items",
        "/manage/facility-types",
        "/manage/facilities",
      ],
    },
    {
      title: "账号与权限",
      paths: ["/manage/users", "/manage/roles", "/manage/audit"],
    },
  ];
  return groups
    .map((group) => ({
      ...group,
      paths: group.paths.filter((path) => paths.includes(path)),
    }))
    .filter((group) => group.paths.length);
});
function pageTitle(path) {
  return (
    titles[path] ||
    modules.find((m) => path === "/manage/" + m.key)?.title ||
    "宿舍报修"
  );
}
function logout() {
  clearSession();
  void router.replace("/login");
}
import { v2 } from "./v2";
import { live } from "./orders";
</script>

<template>
  <button class="skip-link" @click="$refs.content.focus()">跳到主要内容</button>
  <div class="shell">
    <aside>
      <div class="brand">
        <span class="brand-mark" aria-hidden="true">修</span>
        <span>宿舍报修<small>校园服务中心</small></span>
      </div>
      <nav v-if="!live" aria-label="工作区">
        <RouterLink to="/student">学生工作区</RouterLink>
        <RouterLink to="/admin">管理工作区</RouterLink>
        <RouterLink to="/repairer">维修工作区</RouterLink>
      </nav>
      <nav v-if="v2 && session.user" aria-label="已授权工作区">
        <details
          v-for="group in navGroups"
          :key="group.title"
          :open="
            group.paths.some((path) => path === route.path) ||
            group.title === '报修与维修'
          "
        >
          <summary>{{ group.title }}</summary>
          <RouterLink v-for="path in group.paths" :key="path" :to="path">{{
            pageTitle(path)
          }}</RouterLink>
        </details>
        <RouterLink to="/account">个人中心</RouterLink>
      </nav>
      <div v-if="session.user" class="account-summary">
        <p>{{ session.user.realName || session.user.username }}</p>
        <el-button @click="logout">退出登录</el-button>
      </div>
    </aside>
    <main ref="content" tabindex="-1" class="main-content">
      <div class="top">
        <span
          >服务中心 <span aria-hidden="true" class="separator">/</span>
          <strong>{{ pageTitle(route.path) }}</strong></span
        >
      </div>
      <RouterView v-slot="{ Component, route }"
        ><component :is="Component" :key="route.path"
      /></RouterView>
    </main>
  </div>
</template>

<style src="./workspace.css"></style>
