<script setup>
import AddressBook from "./AddressBook.vue";
import { onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { session, clearSession } from "./session";
import { get, explain } from "./v2";
import { http } from "./orders";
const profile = ref(null),
  error = ref(""),
  busy = ref(false);
const passwords = ref({ oldPassword: "", newPassword: "" });
const router = useRouter();
async function run(job) {
  busy.value = true;
  error.value = "";
  try {
    await job();
  } catch (e) {
    error.value = explain(e);
  } finally {
    busy.value = false;
  }
}
onMounted(() =>
  run(async () => {
    if ((session.user?.permissions || []).includes("profile:read"))
      profile.value = await get("/profile");
  }),
);
async function save() {
  await run(async () => {
    profile.value = (
      await http.patch("/v2/profile", {
        version: profile.value.version,
        realName: profile.value.realName,
        phone: profile.value.phone,
      })
    ).data;
    session.user = await get("/auth/me");
  });
}
async function password() {
  await run(async () => {
    await http.post("/v2/profile/password", {
      version: profile.value.version,
      ...passwords.value,
    });
    clearSession();
    await router.replace("/login");
  });
}
</script>
<template>
  <header class="workspace-hero">
    <div>
      <h1>个人中心</h1>
      <p>保持联系方式准确，让预约与维修沟通更顺畅。</p>
    </div>
  </header>
  <el-alert v-if="error" :title="error" type="error" :closable="false" />
  <section v-if="profile" class="panel" v-loading="busy">
    <h2>{{ profile.username }}</h2>
    <el-form label-position="top" @submit.prevent="save"
      ><el-form-item label="姓名"
        ><el-input
          v-model="profile.realName"
          required
          maxlength="50" /></el-form-item
      ><el-form-item label="联系电话"
        ><el-input v-model="profile.phone" maxlength="20"
      /></el-form-item>
      <el-button
        v-if="(session.user?.permissions || []).includes('profile:write')"
        type="primary"
        native-type="submit"
        >保存资料</el-button
      >
    </el-form>
    <el-form
      v-if="(session.user?.permissions || []).includes('profile:password')"
      label-position="top"
      @submit.prevent="password"
    >
      <h2>修改密码</h2>
      <p>修改成功后，请使用新密码重新登录。</p>
      <el-form-item label="原密码"
        ><el-input
          v-model="passwords.oldPassword"
          type="password"
          show-password
          required /></el-form-item
      ><el-form-item label="新密码"
        ><el-input
          v-model="passwords.newPassword"
          type="password"
          show-password
          required /></el-form-item
      ><el-button native-type="submit" :disabled="busy">更新密码</el-button>
    </el-form>
  </section>
  <AddressBook v-if="(session.user?.permissions || []).includes('address:own')" />
</template>
