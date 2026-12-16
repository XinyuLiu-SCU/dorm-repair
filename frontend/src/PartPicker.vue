<script setup>
import { computed } from "vue";
const props = defineProps({ parts: Array, typeId: String });
const material = defineModel({ required: true });
const options = computed(() => props.parts.filter(p => p.enabled).map(p => ({
  ...p, preferred: p.typeIds.includes(props.typeId),
})).sort((a,b) => Number(b.preferred) - Number(a.preferred)));
function choose(id) {
  const part = options.value.find(p => p.id === id);
  const quantity = material.value.quantity;
  material.value = part
    ? {partId:id, version:part.version, name:part.name, spec:part.spec, unit:part.unit, quantity}
    : {name:"", spec:"", unit:"", quantity};
}
</script>
<template>
  <div class="part-picker">
    <el-select :model-value="material.partId || (material.unit != null ? 'manual' : '')" filterable placeholder="搜索配件或选择其他" @change="choose">
      <el-option v-for="p in options" :key="p.id" :value="p.id" :label="[p.name,p.spec].filter(Boolean).join(' · ') + (p.preferred ? '（适用）' : '')"/>
      <el-option label="其他（手填）" value="manual"/>
    </el-select>
    <template v-if="!material.partId && material.unit != null">
      <el-input v-model="material.name" maxlength="100" placeholder="材料名称"/>
      <el-input v-model="material.spec" maxlength="80" placeholder="规格（选填）"/>
      <el-input v-model="material.unit" maxlength="10" placeholder="单位"/>
    </template>
    <el-input-number v-model="material.quantity" aria-label="数量" :min="0.001" :max="100000" :precision="3" :step="0.001"/>
    <span>{{material.unit}}</span>
  </div>
</template>
<style scoped>
.part-picker {display:flex;gap:12px;align-items:center;flex-wrap:wrap;flex:1;min-width:0}
.part-picker > :is(.el-select,.el-input) {flex:1 1 200px}
</style>
