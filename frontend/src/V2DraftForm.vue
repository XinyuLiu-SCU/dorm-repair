<script setup>
import { onBeforeUnmount, onMounted, reactive, ref } from "vue";
import V2AddressForm from "./V2AddressForm.vue";
import { http } from "./orders";
import { useRoute } from "vue-router";
import { session } from "./session";
import { explain, get, post } from "./v2";

const route = useRoute();
defineProps({ historyOnly: Boolean });
const facility = ref(null);
const emit = defineEmits(["submitted"]);
const categories = ref([]);
const quickItems = ref([]);
async function chooseQuick(item) {
  await run(async () => {
    form.categoryId = rootCategoryId(item.categoryId);
    await loadCategoryItems();
    form.itemId = item.id;
  });
}
const items = ref([]);
const addresses = ref([]);
const addressPage = ref(0),
  addressTotal = ref(0);
async function moreAddresses() {
  const result = await get("/addresses", {
    params: { page: addressPage.value, size: 20 },
  });
  addresses.value.push(...result.items.filter((a) => a.enabled !== false));
  addressPage.value++;
  addressTotal.value = result.total;
}
const addingAddress = ref(false);
const busy = ref(false);
const error = ref("");
const saved = ref(null);
const drafts = ref([]);
const draftPage = ref(1),
  draftTotal = ref(0);
const revisionPage = ref(0),
  revisionTotal = ref(0),
  historyDraft = ref(null);
async function loadDrafts() {
  const result = await get("/drafts", {
    params: { page: draftPage.value - 1, size: 20 },
  });
  drafts.value = result.items;
  draftTotal.value = result.total;
}
async function moreHistory() {
  if (!historyDraft.value) return;
  const result = await get("/drafts/" + historyDraft.value.id + "/revisions", {
    params: { page: revisionPage.value, size: 20 },
  });
  revisions.value = [...(revisions.value || []), ...result.items];
  revisionTotal.value = result.total;
  revisionPage.value++;
}
const editing = ref(null);
const revisions = ref(null);
const files = ref([]);
const staged = ref([]);
const historicalImages = ref([]);
const shownRevision = ref(null);
function closeHistory() {
  revisions.value = null;
  shownRevision.value = null;
  for (const image of historicalImages.value) URL.revokeObjectURL(image.url);
  historicalImages.value = [];
}
onBeforeUnmount(() => {
  for (const image of historicalImages.value) URL.revokeObjectURL(image.url);
});
async function discardUploads() {
  await run(async () => {
    const remaining = [];
    for (const image of staged.value) {
      try {
        const m = await get("/images/" + image.id);
        if (m.state === "STAGED")
          await post("/images/" + image.id + "/cancel", {});
        else remaining.push(image);
      } catch {
        remaining.push(image);
      }
    }
    staged.value = remaining;
    if (remaining.length)
      throw new Error("部分图片状态无法确认，已保留；不会删除已绑定图片。");
    files.value = [];
  });
}
async function showRevisionImages(revision) {
  for (const image of historicalImages.value) URL.revokeObjectURL(image.url);
  historicalImages.value = [];
  shownRevision.value = revision.revisionNo;
  await run(async () => {
    const list = await get(
      "/drafts/" +
        revision.draftId +
        "/revisions/" +
        revision.revisionNo +
        "/images",
    );
    for (const image of list) {
      const blob = await get("/images/" + image.id + "/content", {
        responseType: "blob",
      });
      historicalImages.value.push({ ...image, url: URL.createObjectURL(blob) });
    }
  });
}
const form = reactive({
  contactName: "",
  phone: "",
  categoryId: "",
  itemId: "",
  customItemName: "",
  addressId: "",
  description: "",
  timeMode: "WINDOW",
  unattendedWilling: false,
  windowStart: "",
  windowEnd: "",
});

function categoryIds(category) {
  return [category.id, ...(category.children || []).flatMap(categoryIds)];
}

function rootCategoryId(id) {
  return categories.value.find(category => category.ids.includes(id))?.id || "";
}

async function loadCategoryItems() {
  const category = categories.value.find(option => option.id === form.categoryId);
  items.value = category
    ? (await Promise.all(category.ids.map(parentId => get("/catalog/select/items", {
        params: { parentId },
      })))).flat()
    : [];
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

function changeCategory() {
  if (facility.value) return;
  form.itemId = "";
  items.value = [];
  form.customItemName = "";
  return run(loadCategoryItems);
}

function chooseImages(event) {
  const selected = Array.from(event.target.files);
  files.value = [];
  if (
    selected.length + (editing.value?.imageIds?.length || 0) > 6 ||
    selected.some((file) => file.size > 5 * 1024 * 1024)
  ) {
    error.value = "最多选择 6 张图片，每张不超过 5 MiB。";
    event.target.value = "";
    return;
  }
  error.value = "";
  files.value = selected;
}

async function save() {
  await run(async () => {
    const { categoryId, itemId, addressId, timeMode, windowStart, windowEnd } =
      form;
    const customItemName = form.customItemName.trim();
    if (itemId === "other" && !customItemName) throw new Error("请填写具体故障名称。");
    const description = form.description.trim() || (itemId === "other" ? customItemName : "");
    if (!editing.value && staged.value.length) {
      for (const image of staged.value) {
        const state = await get("/images/" + image.id);
        if (state.state === "BOUND") {
          await loadDrafts();
          throw new Error(
            "上次保存可能已完成，图片已经绑定。请从已保存资料继续编辑，不要重复创建。",
          );
        }
      }
    }
    // Saving accepts incomplete but well-formed data; formal submission is validated separately.
    if ((editing.value?.imageIds?.length || 0) + files.value.length > 6)
      throw new Error("每个修订已有图片与新增图片合计最多6张。");
    const payload = {
      ...(description ? { description } : {}),
      ...(itemId === "other" ? {
        needsClassification: true,
        customItemName,
        ...(!facility.value && categoryId ? { categoryId } : {}),
      } : {}),
      ...(itemId && itemId !== "other" ? { itemId } : {}),
      ...(facility.value
        ? {
            facilityId: facility.value.id,
            ...(form.contactName ? { contactName: form.contactName } : {}),
            ...(form.phone ? { phone: form.phone } : {}),
          }
        : addressId
          ? { addressId }
          : {}),
      timeMode,
      unattendedWilling: form.unattendedWilling,
      imageIds: [...(editing.value?.imageIds || [])],
    };
    if (timeMode === "WINDOW") {
      if (!windowStart || !windowEnd || windowStart >= windowEnd)
        throw new Error("请填写有效的维修时间窗口。");
      payload.windowStart = new Date(windowStart).toISOString();
      payload.windowEnd = new Date(windowEnd).toISOString();
    }
    for (const file of files.value) {
      const body = new FormData();
      body.append("file", file);
      const key = file.name + ":" + file.size + ":" + file.lastModified;
      let image = staged.value.find((image) => image.key === key);
      if (!image) {
        image = { ...(await post("/images", body)), key };
        staged.value.push(image);
      }
      payload.imageIds.push(image.id);
    }
    saved.value = editing.value
      ? (
          await http.put("/v2/drafts/" + editing.value.id, {
            ...payload,
            version: editing.value.version,
          })
        ).data
      : await post("/drafts", payload);
    staged.value = staged.value.filter(
      (image) => !payload.imageIds.includes(image.id),
    );
    files.value = [];
    await loadDrafts();
  });
}

async function submit() {
  await run(async () => {
    const draft = await get("/drafts/" + encodeURIComponent(saved.value.id));
    if (!draft.revision?.complete)
      throw new Error("报修资料尚未完整，不能提交工单。");
    await post("/drafts/" + encodeURIComponent(draft.id) + "/submit", {
      version: draft.version,
      revisionId: draft.revision.id,
    });
    saved.value = null;
    editing.value = null;
    facility.value = null;
    await loadDrafts();
    files.value = [];
    Object.assign(form, {
      categoryId: "",
      itemId: "",
      customItemName: "",
      addressId: "",
      description: "",
      timeMode: "WINDOW",
      unattendedWilling: false,
      windowStart: "",
      windowEnd: "",
    });
    items.value = [];
    emit("submitted");
  });
}

async function refreshAddresses(preferredId) {
  addressPage.value = 0;
  addresses.value = [];
  await moreAddresses();
  if (preferredId && !addresses.value.some((a) => a.id === preferredId)) {
    const extra = await get("/addresses/" + preferredId);
    addresses.value.push(extra);
  }
  const selected =
    addresses.value.find((address) => address.id === preferredId) ||
    addresses.value.find((address) => address.id === form.addressId) ||
    addresses.value.find((address) => address.isDefault) ||
    addresses.value[0];
  form.addressId = selected?.id || "";
}

function addressSaved(id) {
  addingAddress.value = false;
  return run(() => refreshAddresses(id));
}

onMounted(() =>
  run(async () => {
    const [tree] = await Promise.all([
      get("/catalog/tree"),
      session.user?.permissions?.includes("address:own") && refreshAddresses(),
    ]);
    categories.value = tree.map(category => ({
      id: category.id,
      name: category.name.split(/[／/]/)[0].trim(),
      ids: categoryIds(category),
    }));
    quickItems.value = await get("/catalog/select/items", {
      params: { quick: true },
    });
    if (route.query.facility) {
      facility.value = await get(
        "/facilities/" + encodeURIComponent(String(route.query.facility)),
      );
      const contact=addresses.value.find(a=>a.isDefault)||addresses.value[0];
      form.contactName=contact?.contactName||session.user?.realName||"";
      form.phone=contact?.phone||"";
      items.value = facility.value.items || [];
      if (items.value[0]) {
        form.itemId = items.value[0].id;
        form.categoryId = items.value[0].categoryId;
      }
    }
    await loadDrafts();
  }),
);

function localTime(value) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);
}
async function restore(row) {
  await run(async () => {
    const draft = await get("/drafts/" + row.id);
    const r = draft.revision;
    facility.value = r.facilityId
      ? await get("/facilities/" + r.facilityId)
      : null;
    form.contactName = r.addressSnapshot?.contactName || "";
    form.phone = r.addressSnapshot?.phone || "";

    const images = await get(
      "/drafts/" + row.id + "/revisions/" + r.revisionNo + "/images",
    );
    editing.value = {
      ...draft,
      imageIds: (Array.isArray(images) ? images : images.items || []).map(
        (image) => image.id,
      ),
    };

    saved.value = null;
    form.categoryId = rootCategoryId(r.categoryId);
    if (facility.value) items.value = facility.value.items || [];
    else await loadCategoryItems();
    Object.assign(form, {
      itemId: r.itemSnapshot?.needsClassification ? "other" : r.itemId || "",
      customItemName: r.itemSnapshot?.customItemName || "",
      addressId: r.sourceAddressId || "",
      description: r.description || "",
      timeMode: r.timeMode || "ANY",
      unattendedWilling: r.unattendedWilling === true,
      windowStart: localTime(r.windowStart),
      windowEnd: localTime(r.windowEnd),
    });
    files.value = [];
  });
}
async function history(row) {
  shownRevision.value = null;
  for (const image of historicalImages.value) URL.revokeObjectURL(image.url);
  historicalImages.value = [];
  await run(async () => {
    historyDraft.value = row;
    revisionPage.value = 0;
    revisions.value = [];
    await moreHistory();
  });
}
async function abandon(row) {
  await run(async () => {
    const draft = await get("/drafts/" + row.id);
    await post("/drafts/" + row.id + "/abandon", { version: draft.version });
    await loadDrafts();
  });
}
</script>

<template>
  <section class="draft">
    <h2>
      {{
        editing
          ? "继续编辑报修资料"
          : facility
            ? "设施报修 · " + facility.name
            : historyOnly ? "报修草稿与历史版本" : "填写报修"
      }}
    </h2>
    <div class="quick-items" v-if="!facility && quickItems.length"><span>常用项目</span> <el-button v-for="item in quickItems.slice(0,8)" :key="item.id" :disabled="busy || !!saved" @click="chooseQuick(item)">{{item.name}}</el-button><small v-if="quickItems.length>8">更多项目请按分类选择。</small></div>
    <el-alert
      v-if="facility"
      :title="
        '已带入设施位置：' +
        ([facility.location?.campusName,facility.location?.buildingName,facility.location?.floorName,facility.location?.roomNo,facility.publicZone].filter(Boolean).join(' / ') || '位置资料未完善，请联系管理员核实') +
        '。请选择可报修事项并填写联系信息。'
      "
      type="info"
      :closable="false"
    />
    <el-collapse v-if="drafts.length"
      ><el-collapse-item title="已保存的报修资料">
        <el-table :data="drafts"
          ><el-table-column prop="id" label="编号" /><el-table-column
            prop="state"
            label="状态"
          /><el-table-column label="操作"
            ><template #default="{ row }"
              ><el-button
                v-if="row.state === 'EDITABLE'"
                link
                @click="restore(row)"
                >继续编辑</el-button
              ><el-button link @click="history(row)">修订历史</el-button
              ><el-popconfirm
                v-if="row.state === 'EDITABLE'"
                title="确认放弃此报修资料？"
                @confirm="abandon(row)"
                ><template #reference
                  ><el-button link>放弃</el-button></template
                ></el-popconfirm
              ></template
            ></el-table-column
          ></el-table
        >
      <p>已保存资料：第 {{draftPage}} 页，共 {{Math.ceil(draftTotal/20)}} 页</p>
      <el-pagination v-model:current-page="draftPage" :total="draftTotal" :page-size="20" layout="total,prev,pager,next" @current-change="run(loadDrafts)"/>
      </el-collapse-item></el-collapse
    >

    <el-dialog
      :model-value="!!revisions"
      title="报修资料 · 修订历史"
      class="blueprint-dialog"
      @close="closeHistory"
      ><article v-for="revision in revisions || []" :key="revision.id">
        <h3>第 {{ revision.revisionNo }} 版</h3>
        <p>{{ revision.description }}</p>
        <p>{{ revision.complete ? "资料完整" : "待完善" }} · {{revision.timeMode==='WINDOW'?'有期望时间窗口':'时间不限'}} · 预计{{revision.estimatedMinutes || '未填写'}}分钟</p>
        <p>{{revision.addressSnapshot?.location?.buildingName}} {{revision.addressSnapshot?.location?.roomNo}} · {{revision.addressSnapshot?.contactName}}</p>
        <el-button :disabled="busy" @click="showRevisionImages(revision)">查看此版本图片</el-button>
      </article><el-button v-if="revisions && revisions.length<revisionTotal" :disabled="busy" @click="run(moreHistory)">加载更多历史修订</el-button><p v-if="shownRevision!==null">当前展示第{{shownRevision}}版历史图片；附件关系来自此修订。</p><div class="revision-images"><img v-for="image in historicalImages" :key="image.id" :src="image.url" alt="历史修订图片" width="180" /></div></el-dialog
    >
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <p v-if="staged.length">{{staged.length}}张上传成功的图片等待保存，重试将复用，避免重复上传。<el-button :disabled="busy" @click="discardUploads">取消未绑定上传</el-button></p>
    <V2AddressForm
      v-if="addingAddress"
      @saved="addressSaved"
      @cancel="addingAddress = false"
    />
    <el-form
      v-if="(!historyOnly || editing) && !saved && !addingAddress"
      label-position="top"
      :disabled="busy"
      @submit.prevent="save"
    >
      <h3>1. 选择故障与维修地点</h3>
      <div class="fields">
        <el-form-item v-if="!facility" label="故障分类">
          <el-select v-model="form.categoryId" filterable @change="changeCategory">
            <el-option v-for="option in categories" :key="option.id" :label="option.name" :value="option.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="故障项目">
          <el-select v-model="form.itemId" :disabled="!form.categoryId && !facility" filterable>
            <el-option v-for="option in items" :key="option.id" :label="option.name" :value="option.id" />
            <el-option label="其他" value="other" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.itemId === 'other'" label="具体故障名称" required>
          <el-input v-model="form.customItemName" maxlength="100" placeholder="例如：床边护栏松动" />
        </el-form-item>
        <el-form-item v-if="!facility" label="我的地址">
          <el-select
            v-model="form.addressId"
            placeholder="选择已保存的地址"
            no-data-text="暂无已保存地址"
            filterable
            ><el-option
              v-for="address in addresses"
              :key="address.id"
              :label="
                [address.buildingName, address.roomNo, address.contactName]
                  .filter(Boolean)
                  .join(' · ') || address.id
              "
              :value="address.id"
          /></el-select>
          <el-button
            v-if="session.user?.permissions?.includes('address:own')"
            link
            type="primary"
            @click="addingAddress = true"
            >新增地址</el-button
          >
          <el-button v-if="addressPage*20<addressTotal" :disabled="busy" @click="run(moreAddresses)">加载更多地址</el-button>
          <small v-if="!addresses.length"
            >填写宿舍楼栋、房间和联系信息后，才能选择地址。</small
          >
        </el-form-item>
        <template v-if="facility"
          ><el-form-item label="联系人"
            ><el-input
              v-model="form.contactName"
              required
              maxlength="80" /></el-form-item
          ><el-form-item label="联系电话"
            ><el-input
              v-model="form.phone"
              required
              maxlength="30" /></el-form-item
        ></template>
        <el-form-item label="方便上门的维修时段">
          <el-select v-model="form.timeMode"
            ><el-option label="时间不限" value="ANY" /><el-option
              label="我来指定时段"
              value="WINDOW"
          /></el-select>
        </el-form-item>
      </div>
      <p class="schedule-help">我们会优先在你指定的时段安排维修；正常安排无需再次确认，师傅需要改期时再通知你。</p>
      <div v-if="form.timeMode === 'WINDOW'" class="fields">
        <el-form-item label="方便上门的开始时间"
          ><input v-model="form.windowStart" type="datetime-local" required
        /></el-form-item>
        <el-form-item label="方便上门的结束时间"
          ><input v-model="form.windowEnd" type="datetime-local" required
        /></el-form-item>
      </div>
      <el-form-item label="无人值守维修意愿"><el-switch v-model="form.unattendedWilling"/><small>默认关闭；仅记录本单意愿，不构成入室授权。资料准备阶段可随时撤回。</small></el-form-item>
      <h3>2. 补充故障说明与图片</h3>
      <el-form-item label="故障描述"
        ><el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          maxlength="2000"
      /></el-form-item>
      <div v-if="editing?.imageIds?.length" class="retained-images">已保留图片 <el-tag v-for="id in editing.imageIds" :key="id" closable @close="editing.imageIds=editing.imageIds.filter(x=>x!==id)">图片 {{id}}</el-tag><small>移除仅影响本次新修订，历史图片不变。</small></div>
      <el-form-item label="故障图片"
        ><input
          type="file"
          accept="image/png,image/jpeg,image/webp"
          multiple
          :disabled="busy"
          @change="chooseImages"
      /></el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy"
        >保存草稿并检查资料</el-button
      >
    </el-form>
    <template v-else-if="saved">
      <p>{{ saved.id }} 号报修资料已保存，{{saved.complete?'资料完整，可提交后重新校验资格。':'资料尚未完整，可稍后继续编辑。'}}</p>
      <el-button @click="restore(saved)">继续编辑资料</el-button>
      <el-button v-if="saved.complete" type="primary" :loading="busy" @click="submit"
        >确认提交工单</el-button
      >
    </template>
  </section>
</template>

<style scoped>
.draft {
  background: white;
  border: 1px solid #dce5ea;
  border-radius: 12px;
  padding: 20px;
  margin: 16px 0;
}
.fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 0 14px;
}
</style>
