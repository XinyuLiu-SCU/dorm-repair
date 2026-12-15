<script setup>
import { onBeforeUnmount, onMounted, ref, watch, computed } from "vue";
import FacilityScanner from "./FacilityScanner.vue";
import { useRoute, useRouter } from "vue-router";
import { session } from "./session";
import { get, explain, allItems } from "./v2";
const router = useRouter();
const route=useRoute();
const managing =
  (session.user?.permissions || []).includes("space:write") &&
  (session.user?.permissions || []).includes("facility:write");
const hierarchy = ref([]);
const tree = ref(null),
  search = ref(""),
  qrUrl = ref("");
const locations = ref({});
watch(search, (value) => tree.value?.filter(value));
const locationLabel=f=>[f.location?.campusName,f.location?.buildingName,f.location?.floorName,f.location?.roomNo,f.publicZone].filter(Boolean).join(' / ')||'位置资料待完善';
async function openFacility(node){await run(async()=>{if(managing){const record=await get('/catalog/admin/facilities/'+node.id);const type=await get('/catalog/admin/facility-types/'+record.facilityTypeId);const building=await get('/catalog/admin/buildings/'+record.buildingId);const campus=await get('/catalog/admin/campuses/'+building.campusId);const floor=record.floorId?await get('/catalog/admin/floors/'+record.floorId):null;const room=record.roomId?await get('/catalog/admin/rooms/'+record.roomId):null;detail.value={...record,typeName:type.name,items:type.items||[],location:{campusName:campus.name,buildingName:building.name,floorName:floor?.name,roomNo:room?.roomNo}};}else detail.value=await get('/facilities/'+node.id);qrUrl.value='';});}async function showQr() {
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

const facilityKeyword=ref("");
const visibleRows=computed(()=>{const q=facilityKeyword.value.trim().toLowerCase();return q?rows.value.filter(x=>[x.name,x.assetNo,x.publicZone].filter(Boolean).join(" ").toLowerCase().includes(q)):rows.value;});
const rows = ref([]),
  page = ref(1),
  total = ref(0),
  error = ref(""),
  busy = ref(false),
  token = ref(""),
  detail = ref(null);
async function run(job) {
  if (busy.value) return;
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
  const data = await get(
    managing ? "/catalog/admin/facilities" : "/facilities",
    {
      params: { page: page.value - 1, size: 20 },
    },
  );
  if(managing){const [campuses,buildings,floors,rooms]=await Promise.all(['campuses','buildings','floors','rooms'].map(k=>allItems('/catalog/admin/'+k)));for(const f of data.items){const b=buildings.find(b=>b.id===f.buildingId);f.location={campusName:campuses.find(c=>c.id===b?.campusId)?.name,buildingName:b?.name,floorName:floors.find(x=>x.id===f.floorId)?.name,roomNo:rooms.find(x=>x.id===f.roomId)?.roomNo};}}
  rows.value = data.items;
  total.value = data.total;
}
onMounted(() =>
  run(async () => {
    await load();
    if(route.query.scan && (session.user?.permissions || []).includes('draft:own')){
      token.value=String(route.query.scan);
      if(!/^[a-f0-9]{64}$/.test(token.value)) throw new Error("无效的设施报修二维码");
      detail.value=await get("/facilities/resolve/"+encodeURIComponent(token.value));
      if(detail.value) await router.replace({path:'/student',query:{view:'report',facility:detail.value.id}});
    }
    if (
      !(session.user?.permissions || []).includes("space:write") ||
      !(session.user?.permissions || []).includes("facility:write")
    )
      return;
    const campuses = await get("/catalog/select/campuses");
    hierarchy.value = campuses.map((x) => ({
      ...x,
      kind: "campuses",
      treeKey: "campuses:" + x.id,
      label: x.name,
    }));
  }),
);
async function loadSpaceNode(node, resolve) {
  if (node.level === 0) {
    resolve(hierarchy.value);
    return;
  }
  const data = node.data;
  const next = { campuses: "buildings", buildings: "floors", floors: "rooms" }[
    data.kind
  ];
  try {
    const spaces = next
      ? await get("/catalog/select/" + next, { params: { parentId: data.id } })
      : [];
    const assets = rows.value
      .filter((asset) =>
        data.kind === "rooms"
          ? asset.roomId === data.id
          : data.kind === "floors"
            ? asset.floorId === data.id && !asset.roomId
            : data.kind === "buildings"
              ? asset.buildingId === data.id && !asset.floorId
              : false,
      )
      .map((asset) => ({
        ...asset,
        kind: "facilities",
        treeKey: "facilities:" + asset.id,
        label: asset.name,
        leaf: true,
      }));
    const children = [
      ...spaces.map((x) => ({
        ...x,
        kind: next,
        treeKey: next + ":" + x.id,
        label: x.name || x.roomNo || String(x.floorNo),
      })),
      ...assets,
    ];
    for (const child of children) locations.value[child.treeKey] = child.label;
    locations.value[data.treeKey] = data.label;
    resolve(children);
  } catch (e) {
    error.value = explain(e);
    resolve([]);
  }
}
</script>
<template>
  <header class="workspace-hero">
    <div>
      <h1>校园设施</h1>
      <p>查看可访问设施，识别二维码并了解可报修项目。</p>
    </div>
  </header>
  <el-alert v-if="error" :title="error" type="error" :closable="false" />
  <FacilityScanner v-if="(session.user?.permissions || []).includes('draft:own')" />
  <section v-if="hierarchy.length" class="panel">
    <h2>空间与设施层级</h2><p>空间按展开加载；设施叶节点对应下方当前资产分页，不代表全部资产。停用空间请到空间管理查看。</p>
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
      lazy :load="loadSpaceNode" :key="page"
      @node-click="
        (node) => {
          if (node.kind === 'facilities') openFacility(node);
        }
      "
    />
  </section>
  <section class="panel" v-loading="busy">
    <el-input v-model="facilityKeyword" placeholder="筛选本页：设施名称、资产编号、区域" clearable/>
    <el-table :data="visibleRows" empty-text="暂无可访问设施"
      ><el-table-column prop="name" label="设施" /><el-table-column
        label="具体位置"
      ><template #default="{row}">{{locationLabel(row)}}</template></el-table-column><el-table-column label="操作"
        ><template #default="{ row }"
          ><el-button
            link
            :disabled="busy" @click="openFacility(row)"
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
      <p>位置：{{locationLabel(detail)}}</p>
      <el-descriptions v-if="detail.assetNo" :column="1"
        ><el-descriptions-item label="资产编号">{{
          detail.assetNo
        }}</el-descriptions-item
        ><el-descriptions-item label="状态">{{
          ({ACTIVE:"正常使用",MAINTENANCE:"维修中",DISABLED:"已停用"}[detail.status]||detail.status)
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
          detail.assetNo && (session.user?.permissions || []).includes('facility:write')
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
          (session.user?.permissions || []).includes('draft:own') && detail.items?.length
        "
        type="primary"
        @click="
          router.push({ path: '/student', query: { view:'report', facility: detail.id } })
        "
        >报修这个设施</el-button
      ></template
    ></el-dialog
  >
</template>
