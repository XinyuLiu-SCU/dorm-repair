<script setup>
import { onMounted, reactive, ref } from "vue";
import { explain, get, post } from "./v2";

const emit = defineEmits(["saved", "cancel"]);
const levels = [
  { key: "campuses", label: "校区" },
  { key: "buildings", label: "宿舍楼" },
  { key: "floors", label: "楼层" },
  { key: "rooms", label: "房间" },
];
const selections = reactive({});
const options = reactive({});
const form = reactive({ contactName: "", phone: "", locationText: "" });
const busy = ref(false);
const error = ref("");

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

async function selectLevel(index) {
  const parent = selections[levels[index].key];
  const children = levels.slice(index + 1);
  for (const { key } of children) {
    selections[key] = "";
    options[key] = [];
  }
  if (children.length && parent) {
    const { key } = children[0];
    await run(async () => {
      options[key] = await get("/catalog/select/" + key, {
        params: { parentId: parent },
      });
    });
  }
}

function saveAddress() {
  return run(async () => {
    const contactName = form.contactName.trim();
    const phone = form.phone.trim();
    if (
      !selections.rooms ||
      !contactName ||
      !/^[0-9+ ()-]{5,30}$/.test(phone)
    ) {
      throw new Error("请选择完整的宿舍位置，填写联系人和有效联系电话。");
    }
    const saved = await post("/addresses", {
      roomId: selections.rooms,
      contactName,
      phone,
      locationText: form.locationText.trim(),
    });
    emit("saved", saved.id);
  });
}

onMounted(() =>
  run(async () => {
    options.campuses = await get("/catalog/select/campuses");
  }),
);
</script>

<template>
  <section class="address-editor">
    <h3>新增报修地址</h3>
    <p>请选择系统登记的宿舍。私人房间报修需要管理员确认入住关系。</p>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-form
      label-position="top"
      :disabled="busy"
      @submit.prevent="saveAddress"
    >
      <div class="location-fields">
        <el-form-item
          v-for="({ key, label }, index) in levels"
          :key="key"
          :label="label"
        >
          <el-select
            v-model="selections[key]"
            :disabled="index > 0 && !selections[levels[index - 1].key]"
            :placeholder="'请选择' + label"
            :no-data-text="'暂无可选' + label"
            filterable
            @change="selectLevel(index)"
          >
            <el-option
              v-for="item in options[key] || []"
              :key="item.id"
              :label="
                item.name || item.roomNo || String(item.floorNo ?? item.id)
              "
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="联系人"
          ><el-input v-model="form.contactName" maxlength="80"
        /></el-form-item>
        <el-form-item label="联系电话"
          ><el-input v-model="form.phone" type="tel" maxlength="30"
        /></el-form-item>
      </div>
      <el-form-item label="补充位置（选填）"
        ><el-input v-model="form.locationText" maxlength="200"
      /></el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy"
        >保存并选用</el-button
      >
      <el-button :disabled="busy" @click="emit('cancel')">取消</el-button>
    </el-form>
  </section>
</template>

<style scoped>
.address-editor {
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
}
.address-editor h3 {
  margin-block: 0 8px;
}
.address-editor p {
  color: var(--muted);
}
.location-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
  gap: 0 12px;
}
</style>
