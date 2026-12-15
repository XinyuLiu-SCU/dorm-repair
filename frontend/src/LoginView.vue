<script setup>
import { authPath } from "./v2";
import { ref } from "vue";
import { useRouter, useRoute } from "vue-router";
import { http, errorMessage } from "./orders";
import { session, clearSession, rolePath, workspacePaths } from "./session";

const router = useRouter();
const route = useRoute();
const entrance=ref("student");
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
    const target=String(route.query.redirect || "");
    const preferred="/"+entrance.value;
    await router.replace(target.startsWith('/facilities?') ? target : workspacePaths().includes(preferred) ? preferred : rolePath());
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
  <section class="campus-auth">
    <img class="campus-auth-photo" src="/images/campus-lake.jpg" alt="校园湖景" />
    <div class="campus-auth-shade"></div>
    <header class="campus-auth-brand"><strong>校园维修服务</strong><span>宿舍报修管理系统 · 课程设计</span></header>
    <div class="campus-auth-copy"><h1>让校园生活，<br>少一点小麻烦。</h1><p>报修、预约、维修进度，一处办理。</p></div>
    <section class="campus-auth-panel" aria-label="账号登录">
      <small>欢迎使用校园维修服务</small><h2>账号登录</h2>
      <el-radio-group v-model="entrance" aria-label="工作端选择"><el-radio-button value="student">学生</el-radio-button><el-radio-button value="repairer">维修人员</el-radio-button><el-radio-button value="admin">管理人员</el-radio-button></el-radio-group>
      <p class="campus-auth-note">选择进入的工作端，实际权限以账号授权为准。</p>
      <el-alert v-if="route.query.reason==='expired'" title="登录已过期或账号权限已变更，请重新登录。" type="warning" :closable="false" />
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <el-form label-position="top" @submit.prevent="login">
        <el-form-item label="账号"><el-input v-model="username" autocomplete="username" placeholder="请输入账号" size="large" /></el-form-item>
        <el-form-item label="密码"><el-input v-model="password" type="password" show-password autocomplete="current-password" placeholder="请输入密码" size="large" /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="pending" size="large" class="campus-auth-submit">登录</el-button>
      </el-form>
      <p class="campus-auth-note">账号密码登录 · 登录有效期8小时<br>如需创建账号或重置密码，请联系系统管理员。</p>
    </section>
    <footer>课程设计演示环境 · 请勿填写真实个人隐私资料</footer>
  </section>
</template>
<style scoped>
.campus-auth{position:relative;min-height:100vh;display:grid;grid-template-columns:minmax(0,1fr) 420px;align-items:center;gap:60px;padding:110px 8vw 70px;box-sizing:border-box;color:white;isolation:isolate}.campus-auth-photo,.campus-auth-shade{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;z-index:-2}.campus-auth-shade{background:linear-gradient(90deg,rgba(20,42,48,.50),rgba(20,42,48,.08));z-index:-1}.campus-auth-brand{position:absolute;left:8vw;top:38px;display:flex;gap:20px;align-items:baseline}.campus-auth-brand strong{font-size:26px;color:white}.campus-auth-brand span{font-size:14px;color:white}.campus-auth-copy h1{font-size:clamp(36px,4vw,64px);line-height:1.35;color:white;margin:0 0 24px}.campus-auth-copy p{color:white;font-size:18px}.campus-auth-panel{padding:38px;background:rgba(250,247,241,.97);border:1px solid #e2dacd;border-radius:18px;color:#5e4132;box-shadow:0 12px 50px #182d2d30}.campus-auth-panel h2{font-size:28px;margin:10px 0 24px;color:#5e4132}.campus-auth-panel small,.campus-auth-note{color:#756c60}.campus-auth-note{font-size:12px;line-height:1.8;margin:14px 0 20px}.campus-auth-submit{width:100%;background:#5e4132;border-color:#5e4132}.campus-auth footer{position:absolute;bottom:24px;left:8vw;color:white;font-size:12px}@media(max-width:800px){.campus-auth{grid-template-columns:1fr;padding:110px 20px 65px;gap:25px}.campus-auth-copy{display:none}.campus-auth-brand{left:24px;top:26px;display:block}.campus-auth-brand span{display:block;margin-top:8px}.campus-auth-panel{max-width:420px;width:100%;box-sizing:border-box;justify-self:center}.campus-auth footer{left:24px}}
</style>
