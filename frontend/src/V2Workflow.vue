<script setup>
import { onBeforeUnmount, onMounted, ref } from "vue";
import {tidyWorkflow} from "./workflowLayout";
import NavigatedViewer from "bpmn-js/lib/NavigatedViewer";
import "bpmn-js/dist/assets/diagram-js.css";
import { explain, get, orderPath } from "./v2";

const props = defineProps({ orderId: { type: String, required: true } });
const container = ref(null);
const workflow = ref(null);
const error = ref("");
const selectedNode = ref("");
const nodeLabels = ref({});
let viewer;
let active = true;

onMounted(async () => {
  try {
    const path = orderPath(props.orderId);
    const [state, xml] = await Promise.all([
      get(path + "/workflow"),
      get(path + "/bpmn", { responseType: "text" }),
    ]);
    if (!active) return;
    viewer = new NavigatedViewer({ container: container.value });
    await viewer.importXML(tidyWorkflow(xml));
    if (!active) return;
    const canvas = viewer.get("canvas");
    const registry = viewer.get("elementRegistry");
    nodeLabels.value = Object.fromEntries(
      registry
        .getAll()
        .map((element) => [
          element.id,
          element.businessObject?.name || element.id,
        ]),
    );
    const current = new Set(state.tasks.map((task) => task.node));
    for (const node of new Set(
      state.activities.filter((item) => item.endedAt).map((item) => item.node),
    )) {
      if (!current.has(node) && registry.get(node))
        canvas.addMarker(node, "visited-node");
    }
    for (const node of current) {
      if (registry.get(node)) canvas.addMarker(node, "current-node");
    }
    viewer.get("eventBus").on("element.click", (event) => {
      selectedNode.value = event.element.id;
    });
    canvas.zoom("fit-viewport");
    workflow.value = state;
  } catch (failure) {
    if (active) error.value = explain(failure);
  }
});

onBeforeUnmount(() => {
  active = false;
  viewer?.destroy();
});
function fit() {
  const canvas = viewer?.get("canvas");
  canvas?.resized();
  canvas?.zoom("fit-viewport");
}
defineExpose({ fit });
function zoom(factor) {
  const canvas = viewer?.get("canvas");
  if (canvas) canvas.zoom(canvas.zoom() * factor);
}
</script>

<template>
  <section class="flow">
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <small>展示实际部署流程；仅整理图形坐标，节点与历史不变。</small>
    <p v-if="!error && !workflow">正在读取流程定义和执行历史…</p>
    <template v-if="workflow">
      <p>
        当前任务：{{
          workflow.tasks.map((task) => task.name || task.node).join("、") ||
          (workflow.ended ? "流程已结束" : "暂无活动任务")
        }}
      </p>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="流程状态">{{
          workflow.ended ? "已结束" : "处理中"
        }}</el-descriptions-item>
        <el-descriptions-item label="当前阶段">{{
          {
            REVIEW: "待审核",
            ASSIGN: "待派单",
            APPOINTMENT: "预约协商",
            START: "待开始维修",
            WORK: "维修中",
            EXCEPTION: "异常协调",
            ACCEPT: "待验收",
            COMPLETED: "已完成",
            REJECTED: "已驳回",
          }[workflow.stage] || workflow.stage
        }}</el-descriptions-item>
        <el-descriptions-item label="流程实例">{{
          workflow.processInstanceId
        }}</el-descriptions-item>
        <el-descriptions-item label="当前处理人">{{
          workflow.tasks.map((task) => task.assignee || "待分配").join("、") ||
          "暂无活动任务"
        }}</el-descriptions-item>
      </el-descriptions>
      <p class="flow-legend">
        绿色粗边框表示当前节点，灰绿色边框表示已记录的完成节点。点击节点查看执行记录。
      </p>
      <el-button @click="zoom(1.2)">放大</el-button
      ><el-button @click="zoom(1 / 1.2)">缩小</el-button
      ><el-button @click="fit">适应画布</el-button>
    </template>
    <div ref="container" class="canvas" />
    <section v-if="workflow && selectedNode" class="node-history">
      <h3>{{ nodeLabels[selectedNode] || selectedNode }}</h3>
      <p
        v-for="(item, index) in workflow.activities.filter(
          (a) => a.node === selectedNode,
        )"
        :key="index"
      >
        {{ nodeLabels[item.node] || item.node }} ·
        {{
          item.startedAt
            ? new Date(item.startedAt).toLocaleString("zh-CN")
            : "—"
        }}
        →
        {{
          item.endedAt
            ? new Date(item.endedAt).toLocaleString("zh-CN")
            : "进行中"
        }}
      </p>
      <p v-if="!workflow.activities.some((a) => a.node === selectedNode)">
        此节点暂无已记录的执行历史。
      </p>
    </section>
    <details v-if="workflow">
      <summary>执行历史（{{ workflow.activities.length }}）</summary>
      <p v-if="workflow.historyTruncated">当前仅显示按开始时间排序的前200条活动，后续活动未完整展示；图中高亮不代表完整执行路径。</p>
      <ol>
        <li v-for="(item, index) in workflow.activities" :key="index">
          {{ nodeLabels[item.node] || item.node }} ·
          {{
            item.startedAt
              ? new Date(item.startedAt).toLocaleString("zh-CN")
              : "—"
          }}
        </li>
      </ol>
    </details>
  </section>
</template>

<style scoped>
.flow {
  margin: 18px 0;
}
.canvas {
  height: 420px;
  background: #f5f8fa;
  border: 1px solid #dce5ea;
  margin: 10px 0;
}
.canvas :deep(.current-node .djs-visual > :first-child) {
  stroke: #176d65 !important;
  stroke-width: 4px !important;
  fill: #d8f5ed !important;
}
.canvas :deep(.visited-node .djs-visual > :first-child) {
  stroke: #518075 !important;
}
</style>
