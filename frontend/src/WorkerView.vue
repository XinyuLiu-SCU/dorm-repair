<script setup>
import { onMounted, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import ScheduleCalendar from "./ScheduleCalendar.vue";
import { session } from "./session";
import { get, explain, allItems } from "./v2";
import { http } from "./orders";
const router = useRouter();
const route = useRoute();
const selectedAppointment = ref(null);
const scheduleDate = ref(new Date().toLocaleDateString("en-CA"));
const appointments = ref([]);
const scheduleLoaded = ref(false);
async function fetchSchedule() {
  const records = [];
  const workerIds = new Set(rows.value.map((worker) => worker.userId));
  const orders = await allItems("/orders");
  for (const order of orders.filter(
    (order) =>
      workerIds.has(order.repairerId) &&
      !["COMPLETED", "REJECTED"].includes(order.stage),
  )) {
    const list = await allItems("/orders/" + order.id + "/appointments");
    records.push(
      ...list
        .filter((a) => ["CONFIRMED", "PROPOSED"].includes(a.status))
        .map((a) => ({ ...a, orderId: order.id })),
    );
  }
  appointments.value = records;
  scheduleLoaded.value = true;
}
async function loadSchedule() {
  await run(fetchSchedule);
}
const admin = session.user.permissions.includes("legacy:admin");
const rows = ref([]),
  total = ref(0),
  page = ref(1),
  error = ref(""),
  busy = ref(false),
  form = ref(null);
const items = ref([]),
  buildings = ref([]);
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
async function load() {
  if (admin) {
    const data = await get("/workers", {
      params: { page: page.value - 1, size: 20 },
    });
    rows.value = data.items;
    total.value = data.total;
  } else rows.value = [await get("/workers/me")];
}
function edit(row) {
  form.value = {
    ...row,
    locked: !!row.userId,
    userId: row.userId || "",
    capacity: row.capacity || 3,
    version: row.version || 0,
    skills: JSON.parse(JSON.stringify(row.skills || [])),
    availability: JSON.parse(JSON.stringify(row.availability || [])).map(
      (w) => ({
        ...w,
        startAt: local(w.startAt),
        endAt: local(w.endAt),
      }),
    ),
  };
}
function local(t) {
  if (!t) return "";
  const d = new Date(t);
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 19);
}
async function save() {
  await run(async () => {
    const f = form.value;
    const availability = f.availability.map((w) => {
      if (!w.startAt || !w.endAt || w.startAt >= w.endAt)
        throw new Error("请检查可用时间的起止范围");
      return {
        startAt: new Date(w.startAt).toISOString(),
        endAt: new Date(w.endAt).toISOString(),
      };
    });
    await http.put(
      "/v2" +
        (admin
          ? "/workers/" + encodeURIComponent(f.userId)
          : "/workers/me/availability"),
      {
        version: f.version,
        availability,
        ...(admin
          ? {
              capacity: f.capacity,
              skills: f.skills,
              baseBuildingId: f.baseBuildingId || null,
            }
          : {}),
      },
    );
    form.value = null;
    await load();
    await fetchSchedule();
  });
}
onMounted(() =>
  run(async () => {
    await load();
    await fetchSchedule();
    if (session.user.permissions.includes("category:write"))
      items.value = await allItems("/catalog/admin/items");
    if (session.user.permissions.includes("space:write"))
      buildings.value = await allItems("/catalog/admin/buildings");
  }),
);
</script>
<template>
  <header class="workspace-hero">
    <div>
      <h1>
        {{
          route.path === "/schedule"
            ? "预约日程"
            : admin
              ? "维修人员与资源"
              : "我的预约日程"
        }}
      </h1>
      <p>查看人员负载、技能和可用窗口，协调每一次上门维修。</p>
    </div>
  </header>
  <el-alert v-if="error" :title="error" type="error" :closable="false" />
  <section class="panel" v-loading="busy">
    <div class="toolbar">
      <h2>资源一览</h2>
      <el-button
        @click="
          run(async () => {
            await load();
            await fetchSchedule();
          })
        "
        >刷新</el-button
      ><el-button v-if="admin" type="primary" @click="edit({})"
        >新增维修人员资料</el-button
      >
    </div>
    <div class="toolbar">
      <label>查看日期 <input v-model="scheduleDate" type="date" /></label
      ><el-button :loading="busy" @click="loadSchedule">刷新预约日历</el-button>
    </div>
    <ScheduleCalendar
      v-if="scheduleLoaded && scheduleDate"
      :workers="rows"
      :appointments="appointments"
      :start-date="scheduleDate"
      @select="selectedAppointment = $event"
    />
    <el-empty v-if="!rows.length" description="暂无维修人员资料" />
    <article v-for="worker in rows" :key="worker.userId" class="worker-card">
      <div class="toolbar">
        <h3>{{ worker.realName || "维修人员 " + worker.userId }}</h3>
        <el-tag
          >当前负载 {{ worker.activeLoad ?? "—" }} /
          {{ worker.capacity }}</el-tag
        ><el-button @click="edit(worker)"
          >维护{{ admin ? "技能与时间" : "可用时间" }}</el-button
        >
      </div>
      <p>技能项目 {{ worker.skills?.length || 0 }} 项</p>
      <div class="schedule">
        <div
          v-for="(window, index) in worker.availability"
          :key="index"
          class="time-window"
        >
          <span>可用窗口</span
          ><strong>{{
            new Date(window.startAt).toLocaleString("zh-CN")
          }}</strong
          ><span>至 {{ new Date(window.endAt).toLocaleString("zh-CN") }}</span>
        </div>
      </div>
      <h3 v-if="worker.appointments?.length">已确认预约</h3>
      <p v-for="appointment in worker.appointments" :key="appointment.id">
        {{ new Date(appointment.startAt).toLocaleString("zh-CN") }} —
        {{ new Date(appointment.endAt).toLocaleString("zh-CN") }}
      </p>
    </article>
    <el-pagination
      v-if="admin"
      v-model:current-page="page"
      :total="total"
      :page-size="20"
      layout="total, prev, pager, next"
      @current-change="
        run(async () => {
          await load();
          await fetchSchedule();
        })
      "
    />
  </section>
  <el-dialog
    :model-value="!!selectedAppointment"
    title="维修预约"
    class="blueprint-dialog"
    @close="selectedAppointment = null"
  >
    <template v-if="selectedAppointment"
      ><h3>工单 {{ selectedAppointment.orderId }}</h3>
      <p>
        {{ new Date(selectedAppointment.startAt).toLocaleString("zh-CN") }} 至
        {{ new Date(selectedAppointment.endAt).toLocaleString("zh-CN") }}
      </p>
      <p>
        {{
          selectedAppointment.status === "CONFIRMED"
            ? "预约已确认"
            : "等待确认，请进入工单处理预约"
        }}
      </p>
      <el-button
        type="primary"
        @click="
          router.push({
            path: admin ? '/admin' : '/repairer',
            query: { order: selectedAppointment.orderId },
          })
        "
        >打开工单处理</el-button
      ></template
    >
  </el-dialog>
  <el-dialog
    :model-value="!!form"
    title="人员资源设置"
    width="min(780px,96vw)"
    @close="form = null"
  >
    <el-form v-if="form" label-position="top" @submit.prevent="save">
      <template v-if="admin">
        <el-form-item label="维修人员账号编号"
          ><el-input v-model="form.userId" :disabled="form.locked" required
        /></el-form-item>
        <el-form-item label="并行工单容量"
          ><el-input-number v-model="form.capacity" :min="1" :max="20"
        /></el-form-item>
        <el-form-item label="驻点楼栋"
          ><el-select v-model="form.baseBuildingId" clearable
            ><el-option
              v-for="b in buildings"
              :key="b.id"
              :value="b.id"
              :label="b.name" /></el-select
        ></el-form-item>
        <h3>维修技能</h3>
        <div v-for="(skill, index) in form.skills" :key="index" class="toolbar">
          <el-select v-model="skill.itemId" filterable
            ><el-option
              v-for="item in items"
              :key="item.id"
              :value="item.id"
              :label="item.name" /></el-select
          ><el-input-number v-model="skill.level" :min="1" :max="5" /><el-button
            @click="form.skills.splice(index, 1)"
            >移除</el-button
          >
        </div>
        <el-button @click="form.skills.push({ itemId: '', level: 1 })"
          >添加技能</el-button
        >
      </template>
      <h3>可用时间</h3>
      <div
        v-for="(window, index) in form.availability"
        :key="index"
        class="toolbar"
      >
        <input
          v-model="window.startAt"
          type="datetime-local"
          step="1"
          required
          aria-label="可用开始时间"
        /><input
          v-model="window.endAt"
          type="datetime-local"
          step="1"
          required
          aria-label="可用结束时间"
        /><el-button @click="form.availability.splice(index, 1)"
          >移除</el-button
        >
      </div>
      <el-button @click="form.availability.push({ startAt: '', endAt: '' })"
        >添加时间窗口</el-button
      >
      <p>保存时会由服务器检查已确认预约和时间冲突。</p>
      <el-button type="primary" native-type="submit" :loading="busy"
        >保存</el-button
      >
    </el-form>
  </el-dialog>
</template>
