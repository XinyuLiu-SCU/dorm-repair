<script setup>
import { computed, onMounted, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { ElMessageBox } from "element-plus";
import { get, post, explain } from "./v2";
import { http } from "./orders";
import { session } from "./session";
const props = defineProps({ compact: Boolean });
const route = useRoute();
const managing = computed(
  () => !props.compact && route.path === "/announcements/manage",
);
const canManage = computed(() =>
  session.user?.permissions?.includes("announcement:manage"),
);
const rows = ref([]),
  total = ref(0),
  page = ref(1),
  keyword = ref(""),
  status = ref("");
const busy = ref(false),
  saving = ref(false),
  error = ref(""),
  detail = ref(null),
  editing = ref(false);
const form = ref({}),
  locations = ref({ campuses: [], buildings: [] });
const categories = {
  MAINTENANCE: "维修通知",
  UTILITY: "停水停电",
  SERVICE: "服务安排",
  GUIDE: "报修须知",
};
const states = {
  DRAFT: "草稿",
  PUBLISHED: "已发布",
  WITHDRAWN: "已撤下",
  EXPIRED: "已过期",
};
const tones = {
  DRAFT: "info",
  PUBLISHED: "success",
  WITHDRAWN: "info",
  EXPIRED: "warning",
};
const size = computed(() => (props.compact ? 5 : 10));
const buildings = computed(() =>
  locations.value.buildings.filter((b) => b.campusId === form.value.campusId),
);
const time = (v) =>
  v ? new Date(v).toLocaleString("zh-CN", { hour12: false }) : "—";
const scopeLabel = (r) =>
  r.scope === "ALL"
    ? "全校"
    : r.scope === "CAMPUS"
      ? r.campusName
      : `${r.campusName} · ${r.buildingName}`;
async function load() {
  busy.value = true;
  error.value = "";
  try {
    const d = await get("/announcements" + (managing.value ? "/admin" : ""), {
      params: {
        page: page.value - 1,
        size: size.value,
        keyword: keyword.value,
        ...(managing.value ? { status: status.value } : {}),
      },
    });
    rows.value = d.items;
    total.value = d.total;
  } catch (e) {
    error.value = explain(e);
  } finally {
    busy.value = false;
  }
}
function search() {
  page.value = 1;
  void load();
}
async function open(row) {
  try {
    detail.value = await get("/announcements/" + row.id);
  } catch (e) {
    error.value = explain(e);
  }
}
async function edit(row) {
  error.value = "";
  try {
    locations.value = await get("/announcements/locations");
    form.value = row
      ? { ...(await get("/announcements/" + row.id)) }
      : {
          title: "",
          content: "",
          category: "MAINTENANCE",
          scope: "ALL",
          campusId: null,
          buildingId: null,
          pinned: false,
          expiresAt: null,
        };
    editing.value = true;
  } catch (e) {
    error.value = explain(e);
  }
}
async function save() {
  if (saving.value) return;
  error.value = "";
  const f = form.value;
  if (!f.title?.trim() || !f.content?.trim()) {
    error.value = "请填写公告标题和正文。";
    return;
  }
  if (
    (f.scope !== "ALL" && !f.campusId) ||
    (f.scope === "BUILDING" && !f.buildingId)
  ) {
    error.value = "请选择完整的发布范围。";
    return;
  }
  saving.value = true;
  try {
    const data = {
      title: f.title.trim(),
      content: f.content.trim(),
      category: f.category,
      scope: f.scope,
      campusId: f.scope === "ALL" ? null : f.campusId,
      buildingId: f.scope === "BUILDING" ? f.buildingId : null,
      pinned: f.pinned,
      expiresAt: f.expiresAt ? new Date(f.expiresAt).toISOString() : null,
    };
    if (f.id) {
      data.version = f.version;
      await http.put("/v2/announcements/" + f.id, data);
    } else await post("/announcements", data);
    editing.value = false;
    await load();
  } catch (e) {
    error.value = explain(e);
    if (e.response?.status === 409) {
      editing.value = false;
      await load();
      error.value = "公告已更新，请重新打开后操作。";
    }
  } finally {
    saving.value = false;
  }
}
async function act(row, action) {
  if (saving.value) return;
  try {
    if (action !== "pin")
      await ElMessageBox.confirm(
        action === "publish"
          ? "确认发布？适用范围内的用户将可以看到此公告。"
          : "确认撤下？撤下后用户将无法查看此公告。",
        "公告管理",
        {
          confirmButtonText: "确认",
          cancelButtonText: "取消",
          type: "warning",
        },
      );
  } catch {
    return;
  }
  saving.value = true;
  error.value = "";
  try {
    await post(`/announcements/${row.id}/${action}`, {
      version: row.version,
      ...(action === "pin" ? { pinned: !row.pinned } : {}),
    });
    await load();
  } catch (e) {
    error.value = explain(e);
    if (e.response?.status === 409) {
      await load();
      error.value = "公告已更新，请核对后重新操作。";
    }
  } finally {
    saving.value = false;
  }
}
watch(
  () => route.path,
  () => {
    page.value = 1;
    keyword.value = "";
    status.value = "";
    detail.value = null;
    void load();
  },
);
onMounted(load);
</script>

<template>
  <section :class="compact ? 'panel notice-widget' : 'notice-page'">
    <header :class="compact ? 'notice-heading' : 'workspace-hero'">
      <div>
        <component :is="compact ? 'h2' : 'h1'">{{
          managing ? "公告管理" : "通知公告"
        }}</component>
        <p v-if="!compact">
          {{
            managing
              ? "发布维修安排、服务通知与报修须知。已发布内容请先撤下再编辑。"
              : "查看适用于你的校区和楼栋的维修服务通知。"
          }}
        </p>
      </div>
      <RouterLink v-if="compact" to="/announcements">查看全部 →</RouterLink>
      <el-button v-else-if="managing" type="primary" @click="edit(null)"
        >新建公告</el-button
      >
      <RouterLink v-else-if="canManage" to="/announcements/manage"
        >管理公告 →</RouterLink
      >
    </header>
    <el-alert
      v-if="error"
      :title="error"
      type="error"
      :closable="false"
      show-icon
    />
    <section v-loading="busy" :class="compact ? '' : 'panel'">
      <div v-if="!compact" class="toolbar notice-filters">
        <el-input
          v-model="keyword"
          placeholder="搜索全部公告标题"
          clearable
          maxlength="120"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select
          v-if="managing"
          v-model="status"
          placeholder="全部状态"
          clearable
          @change="search"
          ><el-option
            v-for="(name, code) in states"
            :key="code"
            :label="name"
            :value="code" /></el-select
        ><el-button @click="search">查询</el-button>
      </div>
      <el-empty
        v-if="!busy && !rows.length"
        :description="
          managing
            ? '暂无公告，点击“新建公告”开始编写。'
            : '暂无适用于你的有效公告。'
        "
        :image-size="compact ? 48 : 80"
      />
      <article v-for="row in rows" :key="row.id" class="notice-row">
        <div class="notice-meta">
          <el-tag v-if="row.pinned" size="small" type="danger" effect="plain"
            >置顶</el-tag
          ><el-tag size="small" effect="plain">{{
            categories[row.category]
          }}</el-tag
          ><el-tag
            v-if="managing"
            size="small"
            :type="tones[row.effectiveStatus]"
            >{{ states[row.effectiveStatus] }}</el-tag
          ><span>{{ scopeLabel(row) }}</span
          ><time>{{ time(row.publishedAt || row.createdAt) }}</time>
        </div>
        <button class="notice-title" @click="open(row)">{{ row.title }}</button>
        <p v-if="!compact" class="notice-preview">
          {{ row.content.slice(0, 120)
          }}{{ row.content.length > 120 ? "…" : "" }}
        </p>
        <div v-if="managing" class="notice-actions">
          <el-button
            v-if="row.status !== 'PUBLISHED'"
            link
            type="primary"
            :disabled="saving"
            @click="edit(row)"
            >编辑</el-button
          ><el-button
            v-if="row.status !== 'PUBLISHED'"
            link
            type="primary"
            :disabled="saving"
            @click="act(row, 'publish')"
            >发布</el-button
          ><el-button
            v-else
            link
            type="warning"
            :disabled="saving"
            @click="act(row, 'withdraw')"
            >撤下</el-button
          ><el-button link :disabled="saving" @click="act(row, 'pin')">{{
            row.pinned ? "取消置顶" : "置顶"
          }}</el-button>
        </div>
      </article>
      <el-pagination
        v-if="!compact && total > size"
        v-model:current-page="page"
        :page-size="size"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="load"
      />
    </section>
  </section>
  <el-dialog
    :model-value="!!detail"
    title="公告详情"
    width="min(700px,94vw)"
    @close="detail = null"
    ><template v-if="detail"
      ><div class="notice-meta">
        <el-tag>{{ categories[detail.category] }}</el-tag
        ><span>{{ scopeLabel(detail) }}</span>
      </div>
      <h2>{{ detail.title }}</h2>
      <p class="notice-meta">
        发布人：{{ detail.publisherName || "尚未发布" }} ·
        {{ time(detail.publishedAt || detail.createdAt) }}
      </p>
      <div class="notice-content">{{ detail.content }}</div>
      <p v-if="detail.expiresAt" class="notice-meta">
        有效至 {{ time(detail.expiresAt) }}
      </p></template
    ></el-dialog
  >
  <el-dialog
    v-model="editing"
    :title="form.id ? '编辑公告' : '新建公告草稿'"
    width="min(740px,94vw)"
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
  >
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-form label-position="top" :disabled="saving" @submit.prevent="save">
      <el-form-item label="公告标题"
        ><el-input v-model="form.title" maxlength="120" show-word-limit
      /></el-form-item>
      <div class="notice-form-grid">
        <el-form-item label="公告类型"
          ><el-select v-model="form.category"
            ><el-option
              v-for="(label, value) in categories"
              :key="value"
              :label="label"
              :value="value" /></el-select></el-form-item
        ><el-form-item label="发布范围"
          ><el-select
            v-model="form.scope"
            @change="
              form.campusId = null;
              form.buildingId = null;
            "
            ><el-option label="全校" value="ALL" /><el-option
              label="指定校区"
              value="CAMPUS" /><el-option
              label="指定楼栋"
              value="BUILDING" /></el-select></el-form-item
        ><el-form-item v-if="form.scope !== 'ALL'" label="校区"
          ><el-select v-model="form.campusId" @change="form.buildingId = null"
            ><el-option
              v-for="c in locations.campuses"
              :key="c.id"
              :label="c.name"
              :value="c.id" /></el-select></el-form-item
        ><el-form-item v-if="form.scope === 'BUILDING'" label="楼栋"
          ><el-select v-model="form.buildingId" :disabled="!form.campusId"
            ><el-option
              v-for="b in buildings"
              :key="b.id"
              :label="b.name"
              :value="b.id" /></el-select
        ></el-form-item>
      </div>
      <el-form-item label="公告正文（纯文字）"
        ><el-input
          v-model="form.content"
          type="textarea"
          :rows="8"
          maxlength="10000"
          show-word-limit /></el-form-item
      ><el-form-item label="失效时间（可不设置）"
        ><el-date-picker
          v-model="form.expiresAt"
          type="datetime"
          placeholder="选择失效时间" /></el-form-item
      ><el-checkbox v-model="form.pinned">置顶展示</el-checkbox>
      <p class="notice-meta">保存后需在列表中点击“发布”才会公开。</p>
    </el-form>
    <template #footer
      ><el-button :disabled="saving" @click="editing = false">取消</el-button
      ><el-button type="primary" :loading="saving" @click="save"
        >保存</el-button
      ></template
    >
  </el-dialog>
</template>

<style scoped>
.notice-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.notice-heading h2 {
  margin: 0;
}
.notice-heading a {
  font-size: 13px;
  text-decoration: none;
}
.notice-row {
  padding: 20px 0;
  border-bottom: 1px solid #dde5ed;
}
.notice-row:last-child {
  border-bottom: 0;
}
.notice-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  color: #68788a;
  font-size: 12px;
  line-height: 1.8;
}
.notice-meta time {
  margin-left: auto;
}
.notice-title {
  border: 0;
  background: transparent;
  color: #243c55;
  font: inherit;
  font-weight: 600;
  font-size: 16px;
  text-align: left;
  padding: 10px 0;
  cursor: pointer;
}
.notice-title:hover {
  color: #2462a4;
  text-decoration: underline;
}
.notice-title:focus-visible {
  outline: 2px solid #2563eb;
  outline-offset: 3px;
}
.notice-preview {
  margin: 0;
  color: #627184;
  font-size: 13px;
  line-height: 1.8;
  overflow-wrap: anywhere;
}
.notice-actions {
  display: flex;
  gap: 12px;
  margin-top: 12px;
}
.notice-content {
  white-space: pre-wrap;
  line-height: 1.9;
  color: #334155;
  overflow-wrap: anywhere;
  padding-block: 16px;
}
.notice-filters {
  margin-bottom: 8px;
}
.notice-filters .el-select {
  width: 150px;
}
.notice-form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 18px;
}
.notice-page > .workspace-hero {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
}
.notice-page > .workspace-hero h1 {
  margin-top: 0;
}
.notice-widget .notice-row {
  padding: 14px 0;
}
.notice-widget .notice-title {
  font-size: 14px;
}
@media (max-width: 600px) {
  .notice-form-grid {
    grid-template-columns: 1fr;
  }
  .notice-meta time {
    margin-left: 0;
  }
  .notice-page > .workspace-hero {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
