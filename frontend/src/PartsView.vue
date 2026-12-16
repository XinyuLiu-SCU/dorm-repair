<script setup>
import { computed, onMounted, ref } from "vue";
import { session } from "./session";
import { get, post, explain } from "./v2";
import { ElMessage } from "element-plus";

const admin = session.user.permissions.includes("legacy:admin");
const catalog = ref({ parts: [], types: [] });
const query = ref("");
const type = ref("");
const draft = ref(null);
const busy = ref(false);
const names = computed(() => new Map(catalog.value.types.map(t => [t.id, t.name])));
const rows = computed(() => catalog.value.parts.filter(p =>
  (!type.value || p.typeIds.includes(type.value)) &&
  [p.name, p.spec, ...p.typeIds.map(id => names.value.get(id))]
    .join(" ").toLowerCase().includes(query.value.trim().toLowerCase())
));

function quantities(totals, unit) {
  return Object.entries(totals).map(([label, count]) => count + " " + label).join("、") || "0 " + unit;
}

async function refresh() {
  try {
    catalog.value = await get("/parts");
  } catch (error) {
    ElMessage.error(explain(error));
  }
}
onMounted(refresh);

async function save(part) {
  if (busy.value) return;
  if (!part.name.trim() || !part.unit.trim()) return ElMessage.warning("请填写名称和单位");
  busy.value = true;
  try {
    const { id, version, name, spec, unit, enabled, typeIds } = part;
    await post("/parts", { id, version, name, spec: spec.trim(), unit, enabled, typeIds });
    draft.value = null;
    await refresh();
    ElMessage.success("配件档案已更新");
  } catch (error) {
    ElMessage.error(error.response?.status === 409 ? "名称和规格重复，或档案已变更，请刷新核对。" : explain(error));
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <section class="panel parts">
    <h2>配件档案</h2>
    <div class="filters">
      <el-input v-model="query" clearable placeholder="搜索配件、规格或设备" />
      <el-select v-model="type" clearable filterable placeholder="全部设备类型">
        <el-option v-for="t in catalog.types" :key="t.id" :label="t.name" :value="t.id" />
      </el-select>
      <el-button v-if="admin" type="primary" @click="draft = {name:'', spec:'', unit:'个', typeIds:[]}">新增配件</el-button>
    </div>
    <el-table :data="rows" empty-text="没有匹配的配件">
      <el-table-column prop="name" label="配件名称" min-width="120"/>
      <el-table-column label="规格" min-width="130"><template #default="{row}">{{row.spec || '—'}}</template></el-table-column>
      <el-table-column label="适用设备" min-width="170"><template #default="{row}">{{row.typeIds.map(id => names.get(id)).join('、') || '未关联'}}</template></el-table-column>
      <el-table-column label="累计使用量" min-width="115">
        <template #default="{row}">{{ quantities(row.usedTotals, row.unit) }}</template>
      </el-table-column>
      <el-table-column label="当前待备数量" min-width="130">
        <template #default="{row}">
          <strong v-if="Object.keys(row.pendingTotals).length" style="color:#995600">{{ quantities(row.pendingTotals, row.unit) }}</strong>
          <span v-else>0 {{ row.unit }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="admin" label="状态" width="90"><template #default="{row}">{{row.enabled ? '启用' : '已停用'}}</template></el-table-column>
      <el-table-column v-if="admin" label="操作" width="150">
        <template #default="{row}">
          <el-button link type="primary" @click="draft = {...row, typeIds:[...row.typeIds]}">编辑</el-button>
          <el-button link type="primary" :disabled="busy" @click="save({...row,enabled:!row.enabled})">{{row.enabled ? '停用' : '启用'}}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-if="admin && draft" :model-value="true" :title="draft.id ? '编辑配件' : '新增配件'" width="min(490px,94vw)" @close="draft=null">
      <el-form label-position="top" @submit.prevent="save(draft)">
        <el-form-item label="配件名称" required><el-input v-model="draft.name" maxlength="60"/></el-form-item>
        <el-form-item label="规格型号"><el-input v-model="draft.spec" maxlength="80" placeholder="选填"/></el-form-item>
        <el-form-item label="适用设备类型">
          <el-select v-model="draft.typeIds" multiple filterable placeholder="可多选">
            <el-option v-for="t in catalog.types" :key="t.id" :value="t.id" :label="t.name" :disabled="!t.enabled"/>
          </el-select>
        </el-form-item>
        <el-form-item label="单位" required><el-input v-model="draft.unit" maxlength="10"/></el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy">保存</el-button>
      </el-form>
    </el-dialog>
  </section>
</template>

<style scoped>
.filters {display:flex; flex-wrap:wrap; gap:16px; margin:20px 0}
.filters > :is(.el-input,.el-select) {width:min(260px,100%)}
.parts :deep(.el-table) {background:#fff;border-radius:16px}
</style>
