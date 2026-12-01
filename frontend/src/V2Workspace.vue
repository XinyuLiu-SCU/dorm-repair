<script setup>
import { computed, nextTick, onMounted, ref } from "vue";
import { useRoute } from "vue-router";
import { session } from "./session";
import { actions, explain, get, orderPath, post, stageNames } from "./v2";
import RecommendationChart from "./RecommendationChart.vue";
import V2DraftForm from "./V2DraftForm.vue";
import OrderHistory from "./OrderHistory.vue";
import V2Workflow from "./V2Workflow.vue";

const props = defineProps({
  role: { type: String, required: true },
  dispatch: Boolean,
});
const route = useRoute();
const page = ref(0);
const size = 20;
const total = ref(0);
const rows = ref([]);
const detail = ref(null);
const action = ref(null);
const fields = ref({});
const recommendations = ref(null);
const error = ref("");
const busy = ref(false);
const showWorkflow = ref(false);
const fullScreen = ref(false);
const workflowViewer = ref(null);
const detailPanel = ref(null);
const stage = ref(props.dispatch ? "ASSIGN" : "");
const taskView = ref(props.role === "repairer");
const statistics = ref(null);
const board = ref(props.role === "repairer");
const permissions = computed(() => session.user?.permissions || []);
const canList = computed(() =>
  permissions.value.some((p) =>
    ["draft:own", "legacy:repairer", "legacy:admin"].includes(p),
  ),
);
const allowed = computed(() =>
  (detail.value?.allowedActions || []).flatMap((code) => actions[code] || []),
);
const title = computed(() =>
  props.dispatch
    ? "智能派单推荐"
    : {
        student: "学生服务",
        repairer: "维修工作台",
        admin: "工单调度",
        account: "个人中心",
      }[props.role],
);
const time = (value) => (value ? new Date(value).toLocaleString("zh-CN") : "—");

async function load() {
  const result = await get(taskView.value ? "/workflow/tasks" : "/orders", {
    params: {
      page: page.value,
      size,
      ...(stage.value && !taskView.value ? { stage: stage.value } : {}),
    },
  });
  rows.value = board.value
    ? await Promise.all(
        result.items.map(async (row) => {
          const full = await get(orderPath(row.orderId ?? row.id));
          return {
            ...row,
            snapshot: full.snapshot,
            appointments: full.appointments,
            roundNo: full.roundNo,
            allowedActions: full.allowedActions,
          };
        }),
      )
    : result.items;
  total.value = result.total;
}

async function run(job) {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  try {
    await job();
  } catch (failure) {
    error.value = explain(failure);
  } finally {
    busy.value = false;
  }
}

function resetPage() {
  page.value = 0;
  return run(load);
}

async function select(row) {
  await run(async () => {
    detail.value = await get(orderPath(row.orderId ?? row.id));
    action.value = null;
    showWorkflow.value = false;
    await nextTick();
    detailPanel.value?.scrollIntoView({ behavior: "smooth", block: "start" });
  });
}

async function openWorkflow(row) {
  await select(row);
  if (detail.value?.id === (row.orderId ?? row.id)) showWorkflow.value = true;
}
async function openRecommendation(row) {
  await select(row);
  if (detail.value?.id === (row.orderId ?? row.id))
    await prepare(actions.ASSIGN[0]);
}
async function prepare(next) {
  await run(async () => {
    recommendations.value =
      next.field === "repairerId"
        ? await get(orderPath(detail.value.id) + "/recommendations")
        : null;
    fields.value = { stars: 5, type: "UNABLE_ENTRY" };
    action.value = next;
  });
}

async function submitAction() {
  const current = detail.value;
  const next = action.value;
  const f = fields.value;
  await run(async () => {
    const data = { version: current.version, ...next.values };
    if (next.field === "appointment") {
      if (!f.startAt || !f.endAt || f.startAt >= f.endAt)
        throw new Error("请选择正确的起止时间。");
      data.startAt = new Date(f.startAt).toISOString();
      data.endAt = new Date(f.endAt).toISOString();
    } else if (next.field === "exception") {
      if (!f.reason?.trim()) throw new Error("请输入异常原因。");
      Object.assign(data, { type: f.type, reason: f.reason.trim() });
    } else if (next.field === "stars") {
      Object.assign(data, {
        stars: f.stars,
        ...(f.comment?.trim() ? { comment: f.comment.trim() } : {}),
      });
    } else if (next.field) {
      if (!f[next.field]?.trim()) throw new Error("请填写本次操作所需的信息。");
      data[next.field] = f[next.field].trim();
    }
    try {
      detail.value = await post(orderPath(current.id) + "/" + next.path, data);
      action.value = null;
      await load();
      if (props.role === "admin" && !props.dispatch)
        statistics.value = await get("/statistics");
    } catch (failure) {
      if (failure.response?.status === 409) {
        action.value = null;
        await load();
        detail.value = await get(orderPath(current.id));
      }
      throw failure;
    }
  });
}

onMounted(() =>
  run(async () => {
    if (props.role === "account" || !canList.value) return;
    await load();
    if (props.role === "admin" && !props.dispatch)
      statistics.value = await get("/statistics");
    if (route.query.order) {
      detail.value = await get(orderPath(String(route.query.order)));
      await nextTick();
      detailPanel.value?.scrollIntoView({ block: "start" });
    }
  }),
);
</script>

<template>
  <header class="workspace-hero" data-enter>
    <div>
      <h1>{{ title }}</h1>
      <p>
        {{
          {
            student: "提交报修、跟进预约并验收维修结果。",
            repairer: "处理预约和维修待办，记录每次维修结果。",
            admin: "审核工单、查看推荐方案并跟进流程。",
            account: "查看当前账号和已分配的权限。",
          }[role]
        }}
      </p>
    </div>
    <div class="hero-actions">
      <RouterLink
        v-if="permissions.includes('legacy:admin') && !dispatch"
        to="/dispatch"
        >智能派单推荐 →</RouterLink
      >
      <RouterLink
        v-if="
          permissions.includes('legacy:admin') ||
          permissions.includes('legacy:repairer')
        "
        to="/schedule"
        >预约日程 →</RouterLink
      >
      <RouterLink v-if="permissions.includes('role:manage')" to="/manage/roles"
        >角色权限矩阵 →</RouterLink
      >
      <RouterLink
        v-if="role === 'student' && permissions.includes('facility:read')"
        to="/facilities"
        >设施与扫码报修 →</RouterLink
      >
    </div>
    <div class="hero-windows" aria-hidden="true">
      <i /><i /><i /><i /><i /><i />
    </div>
  </header>
  <el-alert
    v-if="error"
    :title="error"
    type="error"
    :closable="false"
    show-icon
  />
  <section v-if="role === 'account'" class="panel">
    <h2>{{ session.user?.realName || session.user?.username }}</h2>
    <el-tag
      v-for="permission in permissions"
      :key="permission"
      class="permission"
      >{{ permission }}</el-tag
    >
  </section>
  <template v-else-if="canList">
    <V2DraftForm
      v-if="role === 'student' && permissions.includes('draft:own')"
      @submitted="resetPage"
    />
    <section v-if="statistics" class="panel">
      <div class="metrics">
        <div>
          <span>工单总量</span><strong>{{ statistics.total }}</strong>
        </div>
        <div>
          <span>评价数量</span
          ><strong>{{ statistics.ratings?.count ?? 0 }}</strong>
        </div>
        <div>
          <span>平均评分</span
          ><strong>{{
            Number(statistics.ratings?.average || 0).toFixed(1)
          }}</strong>
        </div>
      </div>
      <h2>工单阶段分布</h2>
      <div
        v-for="item in statistics.byStage"
        :key="'bar' + item.stage"
        class="stage-bar"
      >
        <span>{{ stageNames[item.stage] || item.stage }}</span><el-progress
          :percentage="
            statistics.total
              ? Math.round((item.count / statistics.total) * 100)
              : 0
          "
          :format="() => String(item.count)"
          color="#8b9d77"
        />
      </div>
    </section>
    <section class="panel">
      <div class="toolbar">
        <h2>
          {{ dispatch ? "选择待派单工单" : taskView ? "我的待办" : "工单列表" }}
        </h2>
        <el-switch
          v-model="board"
          aria-label="按阶段显示工单看板"
          active-text="阶段看板"
          @change="resetPage"
        />
        <el-switch
          v-if="!dispatch"
          v-model="taskView"
          aria-label="只显示我的待办"
          active-text="我的待办"
          :disabled="busy"
          @change="resetPage"
        />
        <el-select
          v-if="!taskView && !dispatch"
          v-model="stage"
          placeholder="筛选阶段"
          clearable
          :disabled="busy"
          @change="resetPage"
        >
          <el-option
            v-for="(name, code) in stageNames"
            :key="code"
            :label="name"
            :value="code"
          />
        </el-select>
        <el-button :loading="busy" @click="run(load)">刷新</el-button>
      </div>
      <div v-if="board" class="order-board">
        <section v-for="(name, code) in stageNames" :key="code">
          <h3>{{ name }}</h3>
          <button
            v-for="row in rows.filter((item) => item.stage === code)"
            :key="row.orderId ?? row.id"
            class="order-card"
            @click="select(row)"
          >
            <small>#{{ row.orderId ?? row.id }}</small
            ><strong>{{
              row.title || row.snapshot?.itemSnapshot?.name || "宿舍报修"
            }}</strong
            ><span>{{ row.snapshot?.description }}</span
            ><span>{{
              [
                row.snapshot?.addressSnapshot?.location?.buildingName,
                row.snapshot?.addressSnapshot?.location?.roomNo,
                row.snapshot?.addressSnapshot?.publicZone,
              ]
                .filter(Boolean)
                .join(" / ")
            }}</span>
            <span>第 {{ row.roundNo || 1 }} 轮维修</span>
            <span
              v-if="
                row.appointments?.some(
                  (appointment) => appointment.status === 'CONFIRMED',
                )
              "
              >预约
              {{
                time(
                  row.appointments
                    .filter((appointment) => appointment.status === "CONFIRMED")
                    .slice(-1)[0].startAt,
                )
              }}</span
            >
            <span>{{
              (row.allowedActions || [])
                .flatMap((code) => actions[code] || [])
                .map((action) => action.label)
                .join(" / ") || "等待下一步处理"
            }}</span>
            <span>查看详情 →</span>
          </button>
          <p v-if="!rows.some((row) => row.stage === code)">本页暂无工单</p>
        </section>
      </div>
      <el-table v-else v-loading="busy" :data="rows" empty-text="暂无记录">
        <el-table-column label="编号" width="85"
          ><template #default="{ row }">{{
            row.orderId ?? row.id
          }}</template></el-table-column
        >
        <el-table-column label="报修事项"
          ><template #default="{ row }">{{
            row.title ||
            row.snapshot?.itemSnapshot?.name ||
            row.snapshot?.description ||
            "宿舍报修"
          }}</template></el-table-column
        >
        <el-table-column label="阶段"
          ><template #default="{ row }">{{
            stageNames[row.stage] || row.stage
          }}</template></el-table-column
        >
        <el-table-column label="操作"
          ><template #default="{ row }"
            ><el-button
              link
              type="primary"
              :disabled="busy"
              @click="select(row)"
              >查看详情</el-button
            ><el-button link :disabled="busy" @click="openWorkflow(row)"
              >流程图</el-button
            ><el-button
              v-if="dispatch"
              link
              :disabled="busy"
              @click="openRecommendation(row)"
              >查看智能推荐</el-button
            ></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        :current-page="page + 1"
        :page-size="size"
        :total="total"
        :disabled="busy"
        layout="prev, pager, next"
        @current-change="
          page = $event - 1;
          run(load);
        "
      />
    </section>
    <section v-if="detail" ref="detailPanel" class="panel">
      <h2>
        {{ detail.id }} 号工单（{{ stageNames[detail.stage] || detail.stage }}）
      </h2>
      <p>{{ detail.snapshot?.description }}</p>
      <p>第 {{ detail.roundNo }} 轮维修</p>

      <el-button @click="showWorkflow = !showWorkflow">{{
        showWorkflow ? "收起流程图" : "查看流程图"
      }}</el-button>
      <el-button
        v-for="option in allowed"
        :key="option.label"
        type="primary"
        :disabled="busy"
        @click="prepare(option)"
        >{{ option.label }}</el-button
      >
      <el-dialog
        v-model="showWorkflow"
        :fullscreen="fullScreen"
        @opened="workflowViewer?.fit()"
        title="工单流程 · 执行图纸"
        class="blueprint-dialog"
        width="min(1320px, 96vw)"
        destroy-on-close
      >
        <el-button
          @click="
            fullScreen = !fullScreen;
            nextTick(() => workflowViewer?.fit());
          "
          >{{ fullScreen ? "退出全屏" : "全屏查看流程" }}</el-button
        >
        <V2Workflow
          ref="workflowViewer"
          v-if="showWorkflow"
          :key="detail.id + ':' + detail.version"
          :order-id="detail.id"
        />
      </el-dialog>
      <OrderHistory
        :key="detail.id + ':' + detail.version"
        :order-id="detail.id"
      />
      <el-dialog
        :model-value="!!action"
        :title="action?.label || '工单操作'"
        class="blueprint-dialog"
        width="min(900px,96vw)"
        :close-on-click-modal="false"
        @close="action = null"
      >
        <el-alert v-if="error" :title="error" type="error" :closable="false" />
        <el-form
          v-if="action"
          class="action"
          label-position="top"
          @submit.prevent="submitAction"
        >
          <h3>{{ action.label }}</h3>
          <div v-if="recommendations">
            <el-descriptions :column="1" border>
              <el-descriptions-item label="报修事项">{{
                detail.snapshot?.itemSnapshot?.name
              }}</el-descriptions-item>
              <el-descriptions-item label="报修位置">{{
                [
                  detail.snapshot?.addressSnapshot?.location?.campusName,
                  detail.snapshot?.addressSnapshot?.location?.buildingName,
                  detail.snapshot?.addressSnapshot?.location?.floorName,
                  detail.snapshot?.addressSnapshot?.location?.roomNo,
                  detail.snapshot?.addressSnapshot?.publicZone,
                ]
                  .filter(Boolean)
                  .join(" / ") || "详见工单地址快照"
              }}</el-descriptions-item>
              <el-descriptions-item label="故障描述">{{
                detail.snapshot?.description
              }}</el-descriptions-item>
              <el-descriptions-item label="预计工时"
                >{{
                  detail.snapshot?.estimatedMinutes ?? "—"
                }}
                分钟</el-descriptions-item
              >
              <el-descriptions-item label="预约要求">{{
                detail.snapshot?.timeMode === "WINDOW"
                  ? time(detail.snapshot.windowStart) +
                    " 至 " +
                    time(detail.snapshot.windowEnd)
                  : "时间不限"
              }}</el-descriptions-item>
            </el-descriptions>
            <RecommendationChart :data="recommendations" />

            <el-radio-group
              v-model="fields.repairerId"
              aria-label="推荐维修人员"
            >
              <el-radio
                v-for="person in recommendations.candidates"
                :key="person.repairerId"
                :value="person.repairerId"
              >
                <span class="candidate-heading"
                  >{{ person.realName }} · 综合 {{ person.score }}</span
                >
                选择此人员
              </el-radio>
            </el-radio-group>
          </div>
          <template v-if="action.field === 'appointment'">
            <el-form-item label="开始"
              ><input v-model="fields.startAt" type="datetime-local" required
            /></el-form-item>
            <el-form-item label="结束"
              ><input v-model="fields.endAt" type="datetime-local" required
            /></el-form-item>
          </template>
          <el-form-item v-if="action.field === 'exception'" label="异常类型">
            <el-select v-model="fields.type"
              ><el-option label="无法入室" value="UNABLE_ENTRY" /><el-option
                label="缺少材料"
                value="MISSING_MATERIAL" /><el-option
                label="需要改派"
                value="REASSIGN"
            /></el-select>
          </el-form-item>
          <el-form-item
            v-if="['exception', 'reason'].includes(action.field)"
            label="原因"
            ><el-input v-model="fields.reason" type="textarea"
          /></el-form-item>
          <el-form-item v-if="action.field === 'description'" label="维修结果"
            ><el-input v-model="fields.description" type="textarea"
          /></el-form-item>
          <template v-if="action.field === 'stars'">
            <el-form-item label="评分"
              ><el-rate v-model="fields.stars"
            /></el-form-item>
            <el-form-item label="评价"
              ><el-input v-model="fields.comment" type="textarea"
            /></el-form-item>
          </template>
          <el-button type="primary" native-type="submit" :loading="busy"
            >确认{{ action.label }}</el-button
          >
          <el-button :disabled="busy" @click="action = null">取消</el-button>
        </el-form>
      </el-dialog>
    </section>
  </template>
</template>

<style scoped>
.panel {
  background: white;
  border: 1px solid #dce5ea;
  border-radius: 12px;
  padding: 20px;
  margin: 16px 0;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.toolbar .el-select {
  width: 150px;
}
.permission {
  margin: 6px;
}
.action {
  border-top: 1px solid #dce5ea;
  margin-top: 18px;
}
.el-radio-group {
  display: grid;
  gap: 8px;
}
.el-radio {
  white-space: normal;
  height: auto;
}
</style>
