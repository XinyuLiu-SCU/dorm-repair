<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { session } from "./session";
import { get, allItems, explain } from "./v2";
const router = useRouter();
const hierarchy = ref([]);
const tree = ref(null),
  search = ref(""),
  qrUrl = ref("");
const locations = ref({});
watch(search, (value) => tree.value?.filter(value));
async function openFacility(node) {
  await run(async () => {
    const record = await get("/catalog/admin/facilities/" + node.id);
    const type = await get(
      "/catalog/admin/facility-types/" + record.facilityTypeId,
    );
    detail.value = { ...record, typeName: type.name, items: type.items || [] };
    if (qrUrl.value) URL.revokeObjectURL(qrUrl.value);
    qrUrl.value = "";
  });
}
async function showQr() {
  await run(async () => {
    const blob = await get(
      "/catalog/admin/facilities/" + detail.value.id + "/qr.png",
      { responseType: "blob" },
    );
    if (qrUrl.value) URL.revokeObjectURL(qrUrl.value);
    qrUrl.value = URL.createObjectURL(blob);
  });
}
onBeforeUnmount(() => {
  if (qrUrl.value) URL.revokeObjectURL(qrUrl.value);
});

const rows = ref([]),
  page = ref(1),
  total = ref(0),
  error = ref(""),
  busy = ref(false),
  token = ref(""),
  detail = ref(null);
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
  const data = await get("/facilities", {
    params: { page: page.value - 1, size: 20 },
  });
  rows.value = data.items;
  total.value = data.total;
}
async function resolve() {
  await run(async () => {
    const value = token.value.trim().replace(/^dormrepair:\/\/facility\//, "");
    if (!/^[a-f0-9]{64}$/.test(value))
      throw new Error("请粘贴完整的设施二维码内容");
    detail.value = await get(
      "/facilities/resolve/" + encodeURIComponent(value),
    );
  });
}
onMounted(() =>
  run(async () => {
    await load();
    if (
      !session.user.permissions.includes("space:write") ||
      !session.user.permissions.includes("facility:write")
    )
      return;
    const kinds = ["campuses", "buildings", "floors", "rooms", "facilities"];
    const lists = await Promise.all(
      kinds.map((kind) => allItems("/catalog/admin/" + kind)),
    );
    const nodes = new Map();
    lists.forEach((list, index) =>
      list.forEach((row) =>
        nodes.set(kinds[index] + ":" + row.id, {
          ...row,
          treeKey: kinds[index] + ":" + row.id,
          label: row.name,
          kind: kinds[index],
          children: [],
        }),
      ),
    );
    const roots = [];
    for (const node of nodes.values()) {
      const parent =
        node.kind === "buildings"
          ? "campuses:" + node.campusId
          : node.kind === "floors"
            ? "buildings:" + node.buildingId
            : node.kind === "rooms"
              ? "floors:" + node.floorId
              : node.kind === "facilities"
                ? node.roomId
                  ? "rooms:" + node.roomId
                  : node.floorId
                    ? "floors:" + node.floorId
                    : "buildings:" + node.buildingId
                : null;
      if (parent && nodes.has(parent)) nodes.get(parent).children.push(node);
      else roots.push(node);
    }
    locations.value = Object.fromEntries(
      [...nodes].map(([key, node]) => [key, node.label]),
    );
    hierarchy.value = roots;
  }),
);
</script>
<template>
  <header class="workspace-hero">
    <div>
      <h1>校园设施</h1>
      <p>查看可访问设施，识别二维码并了解可报修项目。</p>
    </div>
  </header>
  <el-alert v-if="error" :title="error" type="error" :closable="false" />
  <section class="panel">
    <el-form @submit.prevent="resolve"
      ><el-form-item label="设施二维码内容"
        ><el-input
          v-model="token"
          placeholder="dormrepair://facility/…" /></el-form-item
      ><el-button native-type="submit" :loading="busy"
        >识别设施</el-button
      ></el-form
    >
  </section>
  <section v-if="hierarchy.length" class="panel">
    <h2>空间与设施层级</h2>
    <el-input
      v-model="search"
      placeholder="查找校区、楼栋、房间或设施"
      clearable
    />
    <el-tree
      ref="tree"
      :filter-node-method="
        (value, node) => !value || node.label.includes(value)
      "
      :data="hierarchy"
      node-key="treeKey"
      :props="{ label: 'label', children: 'children' }"
      default-expand-all
      @node-click="
        (node) => {
          if (node.kind === 'facilities') openFacility(node);
        }
      "
    />
  </section>
  <section class="panel" v-loading="busy">
    <el-table :data="rows" empty-text="暂无可访问设施"
      ><el-table-column prop="name" label="设施" /><el-table-column
        prop="publicZone"
        label="区域"
      /><el-table-column label="操作"
        ><template #default="{ row }"
          ><el-button
            link
            @click="
              run(async () => {
                detail = await get('/facilities/' + row.id);
              })
            "
            >查看设施</el-button
          ></template
        ></el-table-column
      ></el-table
    ><el-pagination
      v-model:current-page="page"
      :total="total"
      :page-size="20"
      layout="total,prev,pager,next"
      @current-change="run(load)"
    />
  </section>
  <el-dialog
    :model-value="!!detail"
    title="设施档案"
    class="blueprint-dialog"
    @close="detail = null"
    ><template v-if="detail"
      ><h2>{{ detail.name }}</h2>
      <p>{{ detail.publicZone }}</p>
      <el-descriptions v-if="detail.assetNo" :column="1"
        ><el-descriptions-item label="资产编号">{{
          detail.assetNo
        }}</el-descriptions-item
        ><el-descriptions-item label="状态">{{
          detail.status
        }}</el-descriptions-item></el-descriptions
      >
      <p v-if="detail.typeName">设施类型：{{ detail.typeName }}</p>
      <p v-if="detail.assetNo">
        位置：{{
          [
            locations["buildings:" + detail.buildingId],
            locations["floors:" + detail.floorId],
            locations["rooms:" + detail.roomId],
            detail.publicZone,
          ]
            .filter(Boolean)
            .join(" / ")
        }}
      </p>
      <el-button
        v-if="
          detail.assetNo && session.user.permissions.includes('facility:write')
        "
        @click="showQr"
        >查看设施二维码</el-button
      >
      <div v-if="qrUrl">
        <img :src="qrUrl" width="220" alt="设施二维码" />
        <p>识别二维码后可查询此设施，访问权限仍由系统校验。</p>
      </div>
      <h3>可报修项目</h3>
      <p v-if="!detail.items?.length">尚未关联可报修事项。</p>
      <el-tag v-for="item in detail.items" :key="item.id">{{
        item.name
      }}</el-tag><el-button
        v-if="
          session.user.permissions.includes('draft:own') && detail.items?.length
        "
        type="primary"
        @click="
          router.push({ path: '/student', query: { facility: detail.id } })
        "
        >报修这个设施</el-button
      ></template
    ></el-dialog
  >
</template>
