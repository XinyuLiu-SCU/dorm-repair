<script setup>
import { onMounted, reactive, ref } from "vue";
import V2AddressForm from "./V2AddressForm.vue";
import { http } from "./orders";
import { useRoute } from "vue-router";
import { session } from "./session";
import { allItems, explain, get, post } from "./v2";

const route = useRoute();
const facility = ref(null);
const emit = defineEmits(["submitted"]);
const categories = ref([]);
const items = ref([]);
const addresses = ref([]);
const addingAddress = ref(false);
const busy = ref(false);
const error = ref("");
const saved = ref(null);
const drafts = ref([]);
const editing = ref(null);
const revisions = ref(null);
const files = ref([]);
const form = reactive({
  contactName: "",
  phone: "",
  categoryId: "",
  itemId: "",
  addressId: "",
  description: "",
  timeMode: "ANY",
  windowStart: "",
  windowEnd: "",
});

function flatten(nodes, parent = "") {
  return nodes.flatMap((node) => {
    const name = parent ? parent + " / " + node.name : node.name;
    return [{ id: node.id, name }, ...flatten(node.children || [], name)];
  });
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
  return run(async () => {
    if (form.categoryId)
      items.value = await get("/catalog/select/items", {
        params: { parentId: form.categoryId },
      });
  });
}

function chooseImages(event) {
  const selected = Array.from(event.target.files);
  files.value = [];
  if (
    selected.length > 6 ||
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
    const description = form.description.trim();
    if (!itemId || (!addressId && !facility.value) || !description)
      throw new Error("请选择故障项目和地址，并填写故障描述。");
    const payload = {
      description,
      categoryId,
      itemId,
      ...(facility.value
        ? {
            facilityId: facility.value.id,
            contactName: form.contactName,
            phone: form.phone,
          }
        : { addressId }),
      timeMode,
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
      payload.imageIds.push((await post("/images", body)).id);
    }
    saved.value = editing.value
      ? (
          await http.put("/v2/drafts/" + editing.value.id, {
            ...payload,
            version: editing.value.version,
          })
        ).data
      : await post("/drafts", payload);
    drafts.value = await allItems("/drafts");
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
    drafts.value = await allItems("/drafts");
    files.value = [];
    Object.assign(form, {
      categoryId: "",
      itemId: "",
      addressId: "",
      description: "",
      timeMode: "ANY",
      windowStart: "",
      windowEnd: "",
    });
    items.value = [];
    emit("submitted");
  });
}

async function refreshAddresses(preferredId) {
  const list = await allItems("/addresses");
  addresses.value = list.filter((address) => address.enabled !== false);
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
    categories.value = flatten(tree);
    if (route.query.facility) {
      facility.value = await get(
        "/facilities/" + encodeURIComponent(String(route.query.facility)),
      );
      items.value = facility.value.items || [];
      if (items.value[0]) {
        form.itemId = items.value[0].id;
        form.categoryId = items.value[0].categoryId;
      }
    }
    drafts.value = await allItems("/drafts");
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
    form.categoryId = r.categoryId || "";
    items.value = form.categoryId
      ? await get("/catalog/select/items", {
          params: { parentId: form.categoryId },
        })
      : [];
    if (facility.value) items.value = facility.value.items || [];
    Object.assign(form, {
      itemId: r.itemId || "",
      addressId: r.sourceAddressId || "",
      description: r.description || "",
      timeMode: r.timeMode || "ANY",
      windowStart: localTime(r.windowStart),
      windowEnd: localTime(r.windowEnd),
    });
    files.value = [];
  });
}
async function history(row) {
  await run(async () => {
    revisions.value = await allItems("/drafts/" + row.id + "/revisions");
  });
}
async function abandon(row) {
  await run(async () => {
    const draft = await get("/drafts/" + row.id);
    await post("/drafts/" + row.id + "/abandon", { version: draft.version });
    drafts.value = await allItems("/drafts");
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
            : "提交报修"
      }}
    </h2>
    <el-alert
      v-if="facility"
      :title="
        '已带入设施位置：' +
        (facility.publicZone || facility.name) +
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
      </el-collapse-item></el-collapse
    >
    <el-dialog
      :model-value="!!revisions"
      title="报修资料 · 修订历史"
      class="blueprint-dialog"
      @close="revisions = null"
      ><article v-for="revision in revisions || []" :key="revision.id">
        <h3>第 {{ revision.revisionNo }} 版</h3>
        <p>{{ revision.description }}</p>
        <p>{{ revision.complete ? "资料完整" : "待完善" }}</p>
      </article></el-dialog
    >
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <V2AddressForm
      v-if="addingAddress"
      @saved="addressSaved"
      @cancel="addingAddress = false"
    />
    <el-form
      v-if="!saved && !addingAddress"
      label-position="top"
      :disabled="busy"
      @submit.prevent="save"
    >
      <div class="fields">
        <el-form-item v-if="!facility" label="故障分类">
          <el-select
            v-model="form.categoryId"
            filterable
            @change="changeCategory"
            ><el-option
              v-for="option in categories"
              :key="option.id"
              :label="option.name"
              :value="option.id"
          /></el-select>
        </el-form-item>
        <el-form-item label="故障项目">
          <el-select
            v-model="form.itemId"
            @change="
              (value) => {
                if (facility)
                  form.categoryId =
                    items.find((item) => item.id === value)?.categoryId || '';
              }
            "
            :disabled="!form.categoryId"
            filterable
            ><el-option
              v-for="option in items"
              :key="option.id"
              :label="option.name"
              :value="option.id"
          /></el-select>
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
        <el-form-item label="预约要求">
          <el-select v-model="form.timeMode"
            ><el-option label="时间不限" value="ANY" /><el-option
              label="指定时间窗口"
              value="WINDOW"
          /></el-select>
        </el-form-item>
      </div>
      <div v-if="form.timeMode === 'WINDOW'" class="fields">
        <el-form-item label="窗口开始"
          ><input v-model="form.windowStart" type="datetime-local" required
        /></el-form-item>
        <el-form-item label="窗口结束"
          ><input v-model="form.windowEnd" type="datetime-local" required
        /></el-form-item>
      </div>
      <el-form-item label="故障描述"
        ><el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          maxlength="2000"
      /></el-form-item>
      <el-form-item label="故障图片"
        ><input
          type="file"
          accept="image/png,image/jpeg,image/webp"
          multiple
          :disabled="busy"
          @change="chooseImages"
      /></el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy"
        >保存报修资料</el-button
      >
    </el-form>
    <template v-else-if="saved">
      <p>{{ saved.id }} 号报修资料 已保存，尚未正式提交。</p>
      <el-button type="primary" :loading="busy" @click="submit"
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
