<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from "vue";
import { useRoute } from "vue-router";
import { session } from "./session";
import { allItems, actions, explain, get, orderPath, post, stageNames } from "./v2";
import RecommendationChart from "./RecommendationChart.vue";
import V2DraftForm from "./V2DraftForm.vue";
import PartPicker from "./PartPicker.vue";
const parts = ref([]);
import OrderHistory from "./OrderHistory.vue";
import V2Workflow from "./V2Workflow.vue";

const props = defineProps({
  role: { type: String, required: true },
  dispatch: Boolean,
  workflow: Boolean,
});
const route = useRoute();
const page = ref(0);
const size = 20;
const total = ref(0);
const rows = ref([]);
const detail = ref(null);
const action = ref(null);
const classificationItems = ref([]);
const fields = ref({});
const recommendations = ref(null);
const missingMaterialReport = computed(() =>
  action.value?.field === "exception" && fields.value.type === "MISSING_MATERIAL",
);
const error = ref("");
const busy = ref(false);
const showWorkflow = ref(false);
const fullScreen = ref(false);
const workflowViewer = ref(null);
const detailPanel = ref(null);
const processingPanel=ref(null);
const keyword=ref("");
const filteredRows=computed(()=>{const q=keyword.value.trim().toLowerCase();return q?rows.value.filter(r=>[r.id,r.orderId,r.title,r.name,stageNames[r.stage]].filter(Boolean).join(" ").toLowerCase().includes(q)):rows.value;});
const studentView = computed(() => String(route.query.view || (route.query.facility ? "report" : "home")));
const stage = ref(props.dispatch ? "ASSIGN" : String(route.query.stage || ""));
const taskView = ref(props.role === "repairer" || route.query.tasks === "1");
const statistics = ref(null);
const stageColors = {
  REVIEW: "#a66813", ASSIGN: "#2868ae", APPOINTMENT: "#8358b1",
  START: "#438dad", WORK: "#16847e", EXCEPTION: "#bd4660",
  ACCEPT: "#d28b38", COMPLETED: "#458341", REJECTED: "#64748b",
};
const stageCount = computed(() => Number(statistics.value?.total) || 0);
const stageBreakdown = computed(() => (statistics.value?.byStage || []).map(item => ({
  ...item,
  color: stageColors[item.stage] || "#94a3b8",
  percent: stageCount.value ? item.count / stageCount.value * 100 : 0,
})));
const stageGradient = computed(() => {
  let start = 0;
  const stops = stageBreakdown.value.filter(item => item.count > 0).map(item => {
    const end = Math.min(start + item.percent, 100);
    const stop = `${item.color} ${start}% ${end}%`;
    start = end;
    return stop;
  });
  if (start < 100) stops.push(`#dbe5ee ${start}% 100%`);
  return `conic-gradient(${stops.join(", ")})`;
});
const board = ref(props.role === "repairer");
const permissions = computed(() => session.user?.permissions || []);
const canList = computed(() =>
  permissions.value.some((p) =>
    ["draft:own", "legacy:repairer", "legacy:admin"].includes(p),
  ),
);
const allowed = computed(() =>
  (detail.value?.allowedActions || [])
    .filter((code) => code !== "REMIND_APPOINTMENT" || !detail.value.appointments?.[0]?.remindedAt)
    .flatMap((code) => actions[code] || []),
);
const title = computed(() =>
  props.workflow
    ? "工作流控制中心"
    : props.dispatch
      ? "派单决策中心"
      : {
          student: "校园报修服务",
          repairer: "维修工作台",
          admin: "审核与业务控制",
          account: "个人中心",
        }[props.role],
);
const reportDateFormat = new Intl.DateTimeFormat("zh-CN", {
  timeZone: "Asia/Shanghai",
  year: "numeric",
  month: "2-digit",
  day: "2-digit", hour:"2-digit", minute:"2-digit", hourCycle:"h23",
});
const reportDate = (value) => value ? reportDateFormat.format(new Date(value)) : "—";
const time = reportDate;
const range = ref([]);
const oldest = ref(false);
const statsRange = ref([]);
const now = ref(Date.now());
const timer = setInterval(() => now.value = Date.now(), 30000);
onUnmounted(() => clearInterval(timer));
const dateParams = dates => dates?.length === 2 ? {fromDate:dates[0],toDate:dates[1]} : {};
const dayKey = stamp => new Intl.DateTimeFormat("sv-SE",{timeZone:"Asia/Shanghai"}).format(stamp);
const loadStats = async () => statistics.value = await get("/statistics",{params:dateParams(statsRange.value)});
function recent(days){
  statsRange.value=days ? [dayKey(Date.now()-(days-1)*86400000),dayKey(Date.now())] : [];
  return run(loadStats);
}
function duration(seconds){
  if(seconds==null || !Number.isFinite(Number(seconds)) || seconds<0) return "—";
  if(seconds<60) return "不足1分钟";
  const minutes=Math.floor(seconds/60), hours=Math.floor(minutes/60);
  if(hours>=24) return Math.floor(hours/24)+"天"+(hours%24?hours%24+"小时":"");
  return (hours?hours+"小时":"")+(minutes%60?minutes%60+"分钟":"");
}
const metricTime = seconds => seconds!=null && seconds<60 ? (seconds<1?"不足1秒":Math.floor(seconds)+"秒") : duration(seconds);
const waiting = row => ["COMPLETED","REJECTED"].includes(row.stage) ? "" :
  duration((now.value-Date.parse(row.stageSince || row.createdAt))/1000);
function visit(row){
  if(!row.visitAt) return "";
  const diff=(Date.parse(row.visitAt)-now.value)/1000;
  const today=dayKey(Date.parse(row.visitAt))===dayKey(now.value);
  return (today?"今天 "+time(row.visitAt).slice(-5):time(row.visitAt))+" · "+(diff>0?"距上门"+duration(diff):"已到上门时间");
}
const visitSlot = computed(()=>detail.value?.appointments?.[0]);
const slot = (a,b) => a && b ? time(a)+" 至 "+(dayKey(Date.parse(a))===dayKey(Date.parse(b))?time(b).slice(-5):time(b)) : "—";


async function load() {
  const result = await get(taskView.value ? "/workflow/tasks" : "/orders", {
    params: {
      ...dateParams(range.value), oldest:oldest.value,
      page: page.value,
      size,
      ...(stage.value && !taskView.value ? { stage: stage.value } : {}),
    },
  });
  rows.value = result.items;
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

async function refreshWorkspace() {
  await run(async () => {
    await load();
    if(statistics.value) await loadStats();
    if (detail.value) detail.value = await get(orderPath(detail.value.id));
  });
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

async function openRecommendation(row) {
  await select(row);
  if (detail.value?.id === (row.orderId ?? row.id))
    await prepare(actions.ASSIGN[0]);
  await nextTick();
  processingPanel.value?.scrollIntoView({behavior:"smooth",block:"start"});
}
async function prepare(next) {
  await run(async () => {
    recommendations.value =
      next.field === "repairerId"
        ? await get(orderPath(detail.value.id) + "/recommendations")
        : null;
    fields.value = { stars: 5, type: "UNABLE_ENTRY", materials: [], needsStudentPresence: false };
    if (["description","exception"].includes(next.field)) {
      parts.value = (await get("/parts")).parts;
      fields.value.material = { quantity: 1 };
      fields.value.materials = (detail.value.requestedMaterials || []).map(m => {
        if (!m.partId || parts.value.some(p => p.enabled && p.id === m.partId && p.version === m.version)) return {...m};
        return {name:m.name, spec:m.spec, unit:m.unit, quantity:m.quantity};
      });
    }
    if (next.values?.decision === "RESUME" && detail.value.exceptionReport?.type === "MISSING_MATERIAL")
      fields.value.reason = "材料已备齐，恢复维修";
    classificationItems.value = next.path === "review" && next.values?.approved && detail.value.snapshot?.itemSnapshot?.needsClassification ? await (detail.value.snapshot.facilityId ? get("/catalog/admin/facilities/"+detail.value.snapshot.facilityId).then(f=>get("/catalog/admin/facility-types/"+f.facilityTypeId)).then(t=>t.items) : allItems("/catalog/admin/items")) : [];
    action.value = next;
  });
}

async function submitAction() {
  const current = detail.value;
  const next = action.value;
  const f = fields.value;
  await run(async () => {
    const data = { version: current.version, ...next.values };
    if (next.path === "review" && next.values?.approved && current.snapshot?.itemSnapshot?.needsClassification) {
      if (!f.itemId) throw new Error("请先归类报修项目。");
      data.itemId = f.itemId;
    }
    if (next.field === "appointment") {
      if (!f.startAt || !f.endAt || f.startAt >= f.endAt)
        throw new Error("请选择正确的起止时间。");
      data.startAt = new Date(f.startAt).toISOString();
      data.endAt = new Date(f.endAt).toISOString();
      data.needsStudentPresence = f.needsStudentPresence;
      if(current.stage==='START' && !f.reason?.trim()) throw new Error("请说明改期原因，方便学生了解变更。");
      if(f.reason?.trim()) data.reason=f.reason.trim();
    } else if (next.field === "exception") {
      if (missingMaterialReport.value) {
        if (!f.material.name?.trim() || !f.material.quantity) throw new Error("请选择或填写配件，并确认数量。");
        data.material = f.material;
      } else if (!f.reason?.trim()) throw new Error("请输入异常原因。");
      data.type = f.type;
      if (f.reason?.trim()) data.reason = f.reason.trim();
    } else if (next.field === "stars") {
      Object.assign(data, {
        stars: f.stars,
        ...(f.comment?.trim() ? { comment: f.comment.trim() } : {}),
      });
    } else if (next.field) {
      if (!f[next.field]?.trim()) throw new Error("请填写本次操作所需的信息。");
      data[next.field] = f[next.field].trim();
    }
    if (next.field === "description") {
      data.materials = (f.materials || []).map((m) => ({
        ...m,
        name: m.name?.trim(),
        quantity: Number(m.quantity),
      }));
      if (
        data.materials.some(
          (m) =>
            !m.name ||
            !Number.isFinite(m.quantity) ||
            m.quantity <= 0 ||
            m.quantity > 100000 ||
            Math.abs(m.quantity * 1000 - Math.round(m.quantity * 1000)) >
              0.000001,
        )
      )
        throw new Error("材料名称必填，数量须为正数且最多三位小数。");
    }
    try {
      detail.value = await post(orderPath(current.id) + "/" + next.path, data);
      action.value = null;
      await load();
      if (props.role === "admin" && !props.dispatch && !props.workflow)
        await loadStats();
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
    if (props.role === "admin" && !props.dispatch && !props.workflow)
      await loadStats();
    if (route.query.order) {
      detail.value = await get(orderPath(String(route.query.order)));
      await nextTick();
      detailPanel.value?.scrollIntoView({ block: "start" });
    }
  }),
);
</script>

<template>
  <header class="workspace-hero" :class="{'student-campus-banner':role==='student' && studentView==='home'}" data-enter>
    <div>
      <h1>{{ title }}</h1>
      <p>
        {{
          {
            student: "选择维修时段，跟进维修进度并验收评价。",
            repairer: "按已安排的时段维修，有变化再发起改期。",
            admin: "审核工单、查看推荐方案并跟进流程。",
            account: "查看当前账号和已分配的权限。",
          }[role]
        }}
      </p>
    </div>
    <div class="hero-actions">
      <el-button v-if="role==='student' && permissions.includes('draft:own')" type="primary" size="large" @click="$router.push('/student?view=report')">我要报修</el-button>
      <el-button v-if="role==='repairer'" type="primary" size="large" @click="taskView=true; resetPage()">处理维修任务</el-button>
      <el-button v-if="role==='admin' && !workflow" type="primary" size="large" @click="$router.push('/admin?stage=REVIEW')">审核工单</el-button>
      <el-button v-if="role==='admin' && !workflow" size="large" @click="$router.push('/dispatch')">审核与派单</el-button>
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
    <section v-if="statistics" class="panel" aria-labelledby="stage-distribution-title">
      <div class="date-controls">
        <strong>按报修时间统计</strong>
        <el-button v-for="days in [0,7,30]" :key="days" :disabled="busy" @click="recent(days)">{{days?'近'+days+'天':'全部'}}</el-button>
        <el-date-picker v-model="statsRange" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" :disabled="busy" @change="run(loadStats)"/>
      </div>
      <h2 id="stage-distribution-title">工单阶段分布</h2>
      <div v-if="stageCount" class="stage-distribution">
        <div class="stage-ring" :style="{ background: stageGradient }" aria-hidden="true">
          <div class="stage-ring-total"><strong>{{ stageCount }}</strong><span>工单总量</span></div>
        </div>
        <ul class="stage-legend" aria-label="各阶段工单数量及占比">
          <li v-for="item in stageBreakdown" :key="item.stage">
            <i :style="{ backgroundColor: item.color }" aria-hidden="true" />
            <span>{{ stageNames[item.stage] || item.stage }}</span>
            <strong>{{ item.count }} 单</strong><span>{{ item.percent.toFixed(1) }}%</span>
          </li>
        </ul>
      </div>
      <el-empty v-else description="暂无工单" :image-size="64" />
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
      <div class="time-metrics">
        <div v-for="(label,key) in {response:'平均响应时长',dispatch:'平均派单时长',repair:'平均每轮维修时长',cycle:'平均处理周期'}" :key="key">
          {{label}}<strong>{{metricTime(statistics.timings?.[key])}}</strong>
        </div>
      </div>
      <small>响应计至首次审核，派单从审核计至首次分配，维修从开工计至提交结果（含等待），处理周期从报修计至验收。仅统计有完整时间记录的样本。</small>
    </section>
    <div v-if="role==='student'" class="service-sections" aria-label="学生报修服务">
      <el-button :type="studentView==='home'?'primary':''" @click="$router.push('/student')">服务首页</el-button>
      <el-button :type="studentView==='report'?'primary':''" @click="$router.push('/student?view=report')">我要报修</el-button>
      <el-button :type="studentView==='orders'&&!taskView?'primary':''" @click="$router.push('/student?view=orders')">我的工单</el-button>
      <el-button :type="taskView?'primary':''" @click="$router.push('/student?view=orders&tasks=1')">待我处理</el-button>
      <el-button :type="studentView==='drafts'?'primary':''" @click="$router.push('/student?view=drafts')">报修草稿</el-button>
      <el-button @click="$router.push('/account')">地址与个人资料</el-button>
    </div>
    <section v-if="role==='student' && studentView==='home'" class="panel service-welcome">
      <h2>宿舍有问题，从这里开始</h2><p>选择故障项目，填写位置与图片；提交后可随时跟进预约和维修进度。</p>
      <el-button type="primary" size="large" @click="$router.push('/student?view=report')">我要报修</el-button>
      <el-button @click="$router.push('/facilities')">设施定位 / 二维码解析</el-button>
      <el-button @click="$router.push('/student?view=orders&tasks=1')">处理预约与验收</el-button>
    </section>
    <V2DraftForm
      v-if="role === 'student' && ['report','drafts'].includes(studentView) && permissions.includes('draft:own')"
      :history-only="studentView==='drafts'"
      @submitted="resetPage"
    />
    <section v-if="role!=='student' || !['report','drafts'].includes(studentView)" class="panel business-orders">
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
        <el-input v-model="keyword" placeholder="筛选本页：编号、报修事项、阶段" clearable style="max-width:280px"/>
        <el-button :loading="busy" @click="refreshWorkspace">刷新</el-button>
      </div>
      <div class="date-controls">
        <strong>报修时间</strong>
        <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" :disabled="busy" @change="resetPage"/>
        <el-button :disabled="busy" @click="oldest=!oldest;resetPage()">{{oldest?'↑ 最早优先':'↓ 最新优先'}}</el-button>
      </div>
      <div v-if="board" class="order-board">
        <section v-for="(name, code) in (role==='repairer' ? Object.fromEntries(Object.entries(stageNames).filter(([code])=>rows.some(row=>row.stage===code))) : stageNames)" :key="code">
          <h3><span class="order-board-status" :style="{ color: stageColors[code] }" aria-hidden="true"></span>{{ name }}</h3>
          <button
            v-for="row in filteredRows.filter((item) => item.stage === code)"
            :key="row.orderId ?? row.id"
            class="order-card" :disabled="busy"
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
            <span v-if="row.exceptionNote">{{ row.exceptionNote }}</span>
            <span>报修时间 {{ reportDate(row.createdAt) }}</span>
            <span v-if="row.roundNo != null">第 {{ row.roundNo }} 轮维修</span>
            <span v-if="role==='admin' && waiting(row)">本阶段已等待 {{waiting(row)}}</span>
            <span v-if="role==='repairer' && row.visitAt" class="visit-time">上门 {{visit(row)}}</span>
            <span>{{
              (row.allowedActions || [])
                .flatMap((code) => actions[code] || [])
                .map((action) => action.label)
                .join(" / ") || "打开详情查看可执行操作"
            }}</span>
            <span>查看详情 →</span>
          </button>
          <p v-if="!rows.some((row) => row.stage === code)">本页暂无工单</p>
        </section>
      </div>
      <el-table v-else v-loading="busy" :data="filteredRows" empty-text="暂无记录">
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
        <el-table-column label="报修时间" min-width="165">
          <template #default="{ row }">
            {{ reportDate(row.createdAt) }}
          </template>
        </el-table-column>
        <el-table-column v-if="role==='admin'" label="本阶段已等待" min-width="125">
          <template #default="{row}">{{waiting(row)||'—'}}</template>
        </el-table-column>
        <el-table-column v-if="role==='repairer'" label="上门安排" min-width="210">
          <template #default="{row}">{{visit(row)||'—'}}</template>
        </el-table-column>
        <el-table-column v-if="stage === 'EXCEPTION' && !taskView" prop="exceptionNote" label="所缺配件或协调原因" min-width="210"/>
        <el-table-column label="阶段"
          ><template #default="{ row }"><span class="order-stage" :data-stage="row.stage">{{
            row.stage === "REVIEW" && row.needsClassification ? "待归类" : stageNames[row.stage] || row.stage
          }}</span></template></el-table-column
        >
        <el-table-column label="操作"
          ><template #default="{ row }"
            ><el-button
              link
              type="primary"
              :disabled="busy"
              @click="select(row)"
              >查看详情</el-button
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
      <el-descriptions :column="2" border>
        <el-descriptions-item label="报修人">{{ detail.studentName || '姓名未登记' }}</el-descriptions-item>
        <el-descriptions-item label="维修人">{{ detail.repairerName || (detail.repairerId ? '姓名未登记' : '待分配') }}</el-descriptions-item>
        <el-descriptions-item label="报修时间">{{time(detail.createdAt)}}</el-descriptions-item>
        <el-descriptions-item label="预计工时">{{detail.snapshot?.estimatedMinutes}} 分钟</el-descriptions-item>
        <el-descriptions-item v-if="role==='student' && ['REVIEW','ASSIGN','APPOINTMENT','START'].includes(detail.stage)" label="已等待" :span="2">{{duration((now-Date.parse(detail.createdAt))/1000)}}</el-descriptions-item>
        <el-descriptions-item label="报修项目">{{detail.snapshot?.itemSnapshot?.name}}</el-descriptions-item>
        <el-descriptions-item v-if="detail.snapshot?.reportedCategory || (detail.snapshot?.itemSnapshot?.needsClassification && detail.snapshot?.categorySnapshot)" label="学生选择的大类">
          {{ (detail.snapshot.reportedCategory || detail.snapshot.categorySnapshot).name }}
        </el-descriptions-item>
        <el-descriptions-item v-if="detail.snapshot?.reportedItemName" label="学生填写的故障名称">
          {{ detail.snapshot.reportedItemName }}
        </el-descriptions-item>
        <el-descriptions-item label="当前阶段">{{stageNames[detail.stage]}}</el-descriptions-item>
        <el-descriptions-item label="期望上门">{{detail.snapshot?.timeMode==='WINDOW'?slot(detail.snapshot.windowStart,detail.snapshot.windowEnd):'时间不限'}}</el-descriptions-item>
        <el-descriptions-item label="上门安排">{{visitSlot?.status==='CONFIRMED'?slot(visitSlot.startAt,visitSlot.endAt):visitSlot?.status==='PROPOSED'?'待确认':'尚未安排'}}</el-descriptions-item>
        <el-descriptions-item v-if="detail.startedAt" label="本轮开工">{{time(detail.startedAt)}}</el-descriptions-item>
        <el-descriptions-item v-if="detail.finishedAt" label="本轮完工">{{time(detail.finishedAt)}}</el-descriptions-item>
        <el-descriptions-item v-if="detail.startedAt && detail.finishedAt" label="本轮耗时">{{duration((Date.parse(detail.finishedAt)-Date.parse(detail.startedAt))/1000)}}</el-descriptions-item>
        <el-descriptions-item v-if="detail.acceptedAt" label="验收时间">{{time(detail.acceptedAt)}}</el-descriptions-item>
        <el-descriptions-item v-if="detail.evaluation?.createdAt" label="评价时间">{{time(detail.evaluation.createdAt)}}</el-descriptions-item>
        <el-descriptions-item label="故障说明" :span="2">{{detail.snapshot?.description}}</el-descriptions-item>
        <el-descriptions-item label="报修地点" :span="2">{{[detail.snapshot?.addressSnapshot?.location?.campusName,detail.snapshot?.addressSnapshot?.location?.buildingName,detail.snapshot?.addressSnapshot?.location?.roomNo,detail.snapshot?.addressSnapshot?.publicZone].filter(Boolean).join(' / ')}}</el-descriptions-item>
      </el-descriptions>
      <p v-if="detail.appointments?.[0]?.status === 'PROPOSED'">
        {{ detail.appointments[0].remindedAt ? '管理员已提醒 · ' : '' }}待学生确认的新时段 {{ time(detail.appointments[0].startAt) }} 至 {{ time(detail.appointments[0].endAt) }}。请在 {{ time(detail.appointments[0].confirmBy) }} 前处理。
      </p>
      <p v-else-if="detail.stage === 'APPOINTMENT' && ['EXPIRED', 'DECLINED'].includes(detail.appointments?.[0]?.status)">尚未安排上门，待师傅重新安排。</p>
      <p v-else-if="detail.stage === 'START' && detail.appointments?.[0]?.status === 'CONFIRMED'">
        {{ detail.appointments[0].notificationOnly ? '已改期，上门时间' : '上门时间' }} {{ time(detail.appointments[0].startAt) }} 至 {{ time(detail.appointments[0].endAt) }}
      </p>
      <el-alert v-if="detail.exceptionReport?.type === 'MISSING_MATERIAL'" title="等待备料" type="warning" :closable="false">
        {{ detail.exceptionReport.note }}
      </el-alert>
      <p>第 {{ detail.roundNo }} 轮维修</p>

      <el-button @click="showWorkflow = !showWorkflow">{{
        showWorkflow ? "收起工作流程" : "查看工作流程"
      }}</el-button>
      <el-button
        v-for="option in allowed"
        :key="option.label"
        type="primary"
        :disabled="busy"
        @click="prepare(option)"
        >{{ option.values?.decision === 'RESUME' && detail.exceptionReport?.type === 'MISSING_MATERIAL' ? '材料已备齐，恢复维修' : option.label }}</el-button
      >
      <el-dialog
        v-model="showWorkflow"
        :fullscreen="fullScreen"
        @opened="workflowViewer?.fit()"
        title="工单工作流程"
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
      <p v-if="detail.stage==='COMPLETED' && role==='student'">{{detail.evaluation ? "你已评价本次维修，感谢反馈。" : "维修已完成，可点击‘评价维修’为本次服务评分并留下意见。"}}</p>
      <section v-if="workflow" class="workflow-main"><h2>实例 {{detail.processInstanceId}} · 第{{detail.roundNo}}轮</h2><V2Workflow :key="'inline:'+detail.id+':'+detail.version" :order-id="detail.id"/></section>

      <component
        ref="processingPanel"
        :is="dispatch || role==='repairer' ? 'section' : 'el-dialog'"
        v-if="action"
        :model-value="!!action"
        :title="action?.label || '工单操作'"
        :class="dispatch || role==='repairer' ? 'task-processing' : 'blueprint-dialog'"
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
          <h3>{{ action.label }}</h3><el-form-item v-if="action.path==='review' && action.values?.approved && detail.snapshot?.itemSnapshot?.needsClassification" label="归类报修项目"><el-select v-model="fields.itemId" filterable placeholder="搜索并选择报修项目"><el-option v-for="item in classificationItems" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item><p v-if="action.field==='appointment'">公共区域改期可直接更新。需要学生在场、开门或重新确认入室安排时，会请学生确认。</p>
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
            <el-form-item label="本次需要学生到场或开门"><el-switch v-model="fields.needsStudentPresence" /></el-form-item>
            <el-form-item label="改期原因"><el-input v-model="fields.reason" type="textarea" maxlength="500" placeholder="说明为什么需要调整时段" /></el-form-item>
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
          <el-form-item v-if="missingMaterialReport" label="所需配件与数量" required>
            <PartPicker v-model="fields.material" :parts="parts" :type-id="detail.snapshot.facilitySnapshot?.facilityTypeId"/>
          </el-form-item>
          <el-form-item v-if="['exception', 'reason'].includes(action.field)" :label="missingMaterialReport ? '补充说明（选填）' : '原因'">
            <el-input
              v-model="fields.reason"
              type="textarea"
              :maxlength="missingMaterialReport ? 500 : 1000"
            />
          </el-form-item>
          <el-form-item v-if="action.field === 'description'" label="维修结果"
            ><el-input v-model="fields.description" type="textarea"
          /></el-form-item>
          <section v-if="action.field==='description'">
            <h3>本轮材料登记</h3>
            <p v-if="detail.requestedMaterials?.length">已带入本轮申请的配件，请核对实际用量。</p>
            <div v-for="(_,index) in fields.materials" :key="index" style="display:flex;gap:12px;margin-bottom:16px">
              <PartPicker v-model="fields.materials[index]" :parts="parts" :type-id="detail.snapshot.facilitySnapshot?.facilityTypeId"/>
              <el-button @click="fields.materials.splice(index,1)">移除</el-button>
            </div>
            <el-button :disabled="fields.materials.length>=20" @click="fields.materials.push({quantity:1})">添加材料</el-button>
          </section>
          <el-form-item v-if="action.field==='repairerId'" label="人工指定合法维修人员编号"><el-input v-model="fields.repairerId" placeholder="也可指定推荐以外的维修人员编号"/><small>仍由后端校验技能、容量和可用时间；推荐不等于自动派单。</small></el-form-item>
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
      </component>
      <OrderHistory
        :key="detail.id + ':' + detail.version + ':' + (detail.appointments?.[0]?.remindedAt || '')"
        :order-id="detail.id" :initial-tab="dispatch ? 'images' : 'events'"
      />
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

/* Student home only: a photo integrated into the existing hero, not a separate card. */
.workspace-hero.student-campus-banner{background:#e9e1d4 url('/images/campus-garden.jpg') right 58% / 60% auto no-repeat;min-height:210px;isolation:isolate}
.student-campus-banner::before{content:"";position:absolute;inset:0;background:linear-gradient(90deg,#e9e1d4 0%,#e9e1d4 38%,rgba(233,225,212,.97) 47%,rgba(233,225,212,.35) 65%,rgba(233,225,212,.04) 100%);z-index:-1}
.student-campus-banner>div:not(.hero-windows){position:relative;z-index:1;max-width:62%}
.student-campus-banner .hero-windows{display:none}
@media(max-width:700px){.workspace-hero.student-campus-banner{background-size:auto 100%;background-position:right center;min-height:200px}.student-campus-banner::before{background:linear-gradient(90deg,#e9e1d4 0%,rgba(233,225,212,.97) 50%,rgba(233,225,212,.65) 100%)}.student-campus-banner>div:not(.hero-windows){max-width:100%}}


.stage-distribution { display: grid; grid-template-columns: minmax(0, 230px) minmax(0, 440px); align-items: center; justify-content: center; gap: 24px 44px; margin: 20px 0 28px; }
.stage-ring { width: 100%; max-width: 230px; aspect-ratio: 1; border-radius: 50%; display: grid; place-items: center; justify-self: center; }
.stage-ring-total { width: 68%; aspect-ratio: 1; border-radius: 50%; background: #fff; display: flex; flex-direction: column; align-items: center; justify-content: center; color: #34475b; }
.stage-ring-total strong { font-size: 2rem; }
.stage-legend { list-style: none; margin: 0; padding: 0; }
.stage-legend li { display: grid; grid-template-columns: 10px minmax(0, 1fr) auto 60px; gap: 9px; align-items: center; padding: 6px 0; border-bottom: 1px solid #cbd8e4; font-variant-numeric: tabular-nums; }
.stage-legend i { width: 10px; height: 10px; border-radius: 50%; }
.stage-legend li > :last-child { text-align: right; }
@media (max-width: 640px) {
  .stage-distribution { grid-template-columns: minmax(0, 1fr); }
  .stage-ring { max-width: 180px; }
}
.date-controls{display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin:12px 0 20px}
.date-controls :deep(.el-date-editor){max-width:310px;min-width:0}
.time-metrics{display:grid;grid-template-columns:repeat(auto-fit,minmax(170px,1fr));gap:14px;margin:20px 0 10px}
.time-metrics div{background:white;padding:16px 20px;border-radius:18px}
.time-metrics strong{display:block;color:#346584;margin-top:6px;font-size:20px}
.visit-time{color:#265d81;font-weight:600}
</style>
