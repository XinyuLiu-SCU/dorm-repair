<script setup>
import { authPath } from "./v2";
import { ref } from "vue";
import { useRouter } from "vue-router";
import { http, errorMessage } from "./orders";
import { session, clearSession, rolePath } from "./session";

const router = useRouter();
const username = ref("");
const password = ref("");
const pending = ref(false);
const error = ref("");

async function login() {
  if (pending.value || !username.value.trim() || !password.value) return;
  pending.value = true;
  error.value = "";
  try {
    const { data } = await http.post(authPath + "/login", {
      username: username.value.trim(),
      password: password.value,
    });
    sessionStorage.setItem("dorm-repair-token", data.accessToken);
    session.user = (await http.get(authPath + "/me")).data;
    await router.replace(rolePath());
  } catch (failure) {
    clearSession();
    error.value =
      failure.response?.status === 401
        ? "账号或密码错误。"
        : errorMessage(failure);
  } finally {
    password.value = "";
    pending.value = false;
  }
}
</script>

<template>
  <section class="login-screen" data-enter>
    <div class="login-art" aria-hidden="true">
      <div class="hero-windows"><i /><i /><i /><i /><i /><i /></div>
    </div>
    <div class="login-form">
      <h1>登录宿舍报修</h1>
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <el-form label-position="top" @submit.prevent="login">
        <el-form-item label="账号"
          ><el-input v-model="username" autocomplete="username"
        /></el-form-item>
        <el-form-item label="密码"
          ><el-input
            v-model="password"
            type="password"
            autocomplete="current-password"
        /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="pending"
          >登录</el-button
        >
      </el-form>
    </div>
  </section>
</template>
