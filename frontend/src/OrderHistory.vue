<script setup>
import { onBeforeUnmount, ref, watch } from "vue";
import { get, explain, orderPath } from "./v2";
const props = defineProps({ orderId: { type: String, required: true }, initialTab: {type:String, default:"events"} });
const tab = ref(props.initialTab),
  page = ref(1),
  total = ref(0),
  rows = ref([]),
  images = ref([]),
  error = ref(""),
  busy = ref(false);
const eventNames = {
  SUBMITTED: "提交报修",
  REVIEWED: "管理员审核",
  ASSIGNED: "分配维修人员",
  APPOINTMENT_PROPOSED: "提出维修预约",
  APPOINTMENT_AUTO_SCHEDULED: "按学生所选时段安排维修",
  APPOINTMENT_NOTIFIED: "已更新上门时间",
  APPOINTMENT_REMINDER: "提醒学生确认",
  APPOINTMENT_EXPIRED: "改期确认超时",
  APPOINTMENT_DECIDED: "确认或调整预约",
  REPAIR_STARTED: "开始维修",
  RESULT_SUBMITTED: "提交维修结果",
  MATERIAL_SUPPLEMENTED: "补充缺件明细",
  EXCEPTION_REPORTED: "报告维修异常",
  EXCEPTION_HANDLED: "处理维修异常",
  EVALUATED: "提交维修评价",
  ACCEPTED: "验收通过",
  REWORK_REQUESTED: "申请返工",
};
const statusNames = {
  PROPOSED: "等待确认",
  CONFIRMED: "预约已确认",
  DECLINED: "预约已拒绝",
  CANCELED: "预约已取消",
  EXPIRED: "确认超时 · 待重新安排",
};
const materialLinks = ref({});
const materialScanPage = ref(0),
  materialScanTotal = ref(null);
function rememberEvents(events) {
  for (const event of events) {
    if (event.action === "RESULT_SUBMITTED" && event.details?.recordId)
      materialLinks.value[event.details.recordId] = event.details;
  }
}
async function scanMaterials() {
  if (busy.value) return;
  busy.value = true;
  try {
    const data = await get(orderPath(props.orderId) + "/events", {
      params: { page: materialScanPage.value, size: 100 },
    });
    rememberEvents(data.items);
    materialScanPage.value++;
    materialScanTotal.value = data.total;
  } catch (e) {
    error.value = explain(e);
  } finally {
    busy.value = false;
  }
}
let generation = 0;
function clearImages() {
  for (const image of images.value) URL.revokeObjectURL(image.url);
  images.value = [];
}
async function load() {
  const request = ++generation;
  busy.value = true;
  error.value = "";
  clearImages();
  const created = [];
  try {
    const path = orderPath(props.orderId);
    if (tab.value === "images") {
      const list = await get(path + "/images");
      const result = created;
      for (const image of Array.isArray(list) ? list : list.items || []) {
        const blob = await get(path + "/images/" + image.id + "/content", {
          responseType: "blob",
        });
        result.push({ ...image, url: URL.createObjectURL(blob) });
      }
      if (request === generation) images.value = result;
      else for (const image of result) URL.revokeObjectURL(image.url);
    } else {
      const data = await get(path + "/" + tab.value, {
        params: { page: page.value - 1, size: 20 },
      });
      if (request === generation) {
        rows.value = data.items;
        total.value = data.total;
        if (tab.value === "events") rememberEvents(data.items);
        if (tab.value === "records" && materialScanPage.value === 0) {
          const events = await get(path + "/events", {
            params: { page: 0, size: 100 },
          });
          if (request === generation) {
            rememberEvents(events.items);
            materialScanPage.value = 1;
            materialScanTotal.value = events.total;
          }
        }
      }
    }
  } catch (e) {
    for (const image of created) URL.revokeObjectURL(image.url);
    if (request === generation) error.value = explain(e);
  } finally {
    if (request === generation) busy.value = false;
  }
}
watch(
  () => [props.orderId, tab.value],
  () => {
    page.value = 1;
    rows.value = [];
    void load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  generation++;
  clearImages();
});
</script>
<template>
  <section class="order-history">
    <h3>工单档案</h3>
    <el-radio-group v-model="tab" aria-label="工单档案类型"
      ><el-radio-button value="events">操作历史</el-radio-button
      ><el-radio-button value="appointments">预约记录</el-radio-button
      ><el-radio-button value="records">维修记录</el-radio-button
      ><el-radio-button value="images"
        >报修图片</el-radio-button
      ></el-radio-group
    >
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <div v-loading="busy">
      <template v-if="tab === 'images'"
        ><el-empty
          v-if="!images.length && !busy"
          description="暂无报修图片" /><img
          v-for="image in images"
          :key="image.id"
          :src="image.url"
          alt="工单报修图片"
          style="max-width: 240px; border-radius: 24px; margin: 16px"
      /></template>
      <template v-else
        ><el-empty v-if="!rows.length && !busy" description="暂无记录" />
        <article
          v-for="(row, index) in rows"
          :key="row.id || index"
          class="history-entry"
        >
          <strong>{{
            (row.notificationOnly && row.status === "CONFIRMED" ? "已通知改期" : null) ||
            row.description ||
            eventNames[row.action] ||
            row.action ||
            row.type ||
            row.eventType ||
            statusNames[row.status] ||
            row.status ||
            "工单记录"
          }}</strong>
          <p v-if="row.reason || row.note">{{ row.reason || row.note }}</p>
          <template v-if="tab === 'appointments'">
            <p v-if="row.proposerName">提出人 {{ row.proposerName }} · {{ new Date(row.createdAt).toLocaleString("zh-CN") }}</p>
            <p v-if="row.previousStartAt">原时段 {{ new Date(row.previousStartAt).toLocaleString("zh-CN") }} 至 {{ new Date(row.previousEndAt).toLocaleString("zh-CN") }}</p>
            <p v-if="row.deciderName">处理人 {{ row.deciderName }}<span v-if="row.decidedAt"> · {{ new Date(row.decidedAt).toLocaleString("zh-CN") }}</span></p>
            <p v-if="row.decisionReason">{{ row.decisionReason }}</p>
            <p v-if="row.status === 'PROPOSED' && row.confirmBy">确认截止 {{ new Date(row.confirmBy).toLocaleString("zh-CN") }}</p>
          </template>
          <template v-if="tab==='records'"><p>维修记录 {{row.id}}<span v-if="materialLinks[row.id]"> · 第{{materialLinks[row.id].round}}轮</span></p><ul v-if="materialLinks[row.id]?.materials?.length"><li v-for="(material,index) in materialLinks[row.id].materials" :key="index">{{material.name}} {{material.spec}} × {{material.quantity}}{{material.unit}}</li></ul><p v-else>{{materialLinks[row.id]?'本轮未登记材料':'本轮材料关联尚未载入，请继续读取事件记录。'}}</p></template>
          <p v-if="row.details?.round">第 {{row.details.round}} 轮 · 维修记录 {{row.details.recordId || '—'}}</p>
          <ul v-if="row.details?.materials?.length"><li v-for="(material,index) in row.details.materials" :key="index">{{material.name}} {{material.spec}} × {{material.quantity}}{{material.unit}}</li></ul>
          <p>
            {{
              row.startAt
                ? new Date(row.startAt).toLocaleString("zh-CN")
                : row.createdAt
                  ? new Date(row.createdAt).toLocaleString("zh-CN")
                  : ""
            }}{{
              row.endAt
                ? " 至 " + new Date(row.endAt).toLocaleString("zh-CN")
                : ""
            }}
          </p>
        </article>
        <el-button v-if="tab==='records'&&(materialScanTotal===null || materialScanPage*100<materialScanTotal)" :disabled="busy" @click="scanMaterials">继续查找本页维修材料（按真实recordId关联）</el-button>
        <el-pagination
          v-model:current-page="page"
          :total="total"
          :page-size="20"
          layout="total, prev,pager,next"
          @current-change="load"
      /></template>
    </div>
  </section>
</template>
