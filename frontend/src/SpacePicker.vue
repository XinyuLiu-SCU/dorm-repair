<script setup>
import { onMounted, reactive, ref } from "vue";
import { get, explain } from "./v2";
const props = defineProps({
  modelValue: { type: String, default: "" },
  initial: { type: Object, default: () => ({}) },
});
const emit = defineEmits(["update:modelValue"]);
const levels = [
  ["campuses", "校区", "campusId"],
  ["buildings", "楼栋", "buildingId"],
  ["floors", "楼层", "floorId"],
  ["rooms", "房间", "roomId"],
];
const chosen = reactive({}),
  options = reactive({});
const busy = ref(false),
  error = ref("");
async function change(index) {
  if (busy.value) return;
  error.value = "";
  for (const [key] of levels.slice(index + 1)) {
    chosen[key] = "";
    options[key] = [];
  }
  emit("update:modelValue", index === 3 ? chosen.rooms : "");
  if (index === 3 || !chosen[levels[index][0]]) return;
  busy.value = true;
  try {
    options[levels[index + 1][0]] = await get(
      "/catalog/select/" + levels[index + 1][0],
      { params: { parentId: chosen[levels[index][0]] } },
    );
  } catch (e) {
    error.value = explain(e);
  } finally {
    busy.value = false;
  }
}
onMounted(async () => {
  busy.value = true;
  try {
    options.campuses = await get("/catalog/select/campuses");
    for (let i = 0; i < levels.length; i++) {
      const [key, , field] = levels[i];
      chosen[key] = String(
        props.initial[field] || (i === 3 ? props.modelValue : "") || "",
      );
      if (i < 3 && chosen[key])
        options[levels[i + 1][0]] = await get(
          "/catalog/select/" + levels[i + 1][0],
          { params: { parentId: chosen[key] } },
        );
    }
  } catch (e) {
    error.value = explain(e);
  } finally {
    busy.value = false;
  }
});
</script>
<template><div class="space-picker"><el-alert v-if="error" :title="error" type="error" :closable="false"/><el-form-item v-for="([key,label],index) in levels" :key="key" :label="label"><el-select v-model="chosen[key]" :aria-label="'地址'+label" :disabled="busy || (index>0&&!chosen[levels[index-1][0]])" filterable :placeholder="'选择'+label" @change="change(index)"><el-option v-for="o in options[key]||[]" :key="o.id" :value="o.id" :label="o.name || o.roomNo || String(o.floorNo)"/></el-select></el-form-item></div></template>
