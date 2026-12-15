<script setup>
defineProps({ data: { type: Object, required: true } });
const dimensions = [
  { key: "skill", label: "技能匹配" },
  { key: "load", label: "工作负载评分" },
  { key: "location", label: "位置便利程度" },
];
const reasons = {
  ACCOUNT_PERMISSION: "账号没有维修权限",
  SKILL_MISMATCH: "技能不匹配",
  CAPACITY: "当前工单已达到容量上限",
  TIME_CONFLICT: "没有符合要求的空闲时间",
};
</script>
<template>
  <section class="recommendation-chart">
    <h3>候选维修人员对比</h3>
    <p>
      分数由后端计算。技能占
      {{ Math.round(data.weights.skill * 100) }}%、工作负载占
      {{ Math.round(data.weights.load * 100) }}%、位置占
      {{ Math.round(data.weights.location * 100) }}%。各项满分
      100，分数越高越适合本次工单。
    </p>
    <el-empty
      v-if="!data.candidates.length"
      description="暂时没有符合技能、容量和时间要求的维修人员"
    />
    <article
      v-for="(person,index) in data.candidates"
      :key="person.repairerId"
      class="candidate-comparison"
    >
      <h4>
        第{{index+1}}名 · {{ person.realName }} <span>综合评分 {{ person.score }}</span>
      </h4>
      <div
        v-for="dimension in dimensions"
        :key="dimension.key"
        class="comparison-row"
      >
        <span>{{ dimension.label }}</span><el-progress
          :percentage="Number(person.components[dimension.key])"
          :format="(value) => value.toFixed(1)"
          :stroke-width="12"
          :color="
            dimension.key === 'skill'
              ? '#8b9d77'
              : dimension.key === 'load'
                ? '#d4a373'
                : '#75a191'
          "
        />
      </div>
      <p>
        当前在办工单 {{ person.activeLoad }} 件，建议上门
        {{ new Date(person.suggestedStart).toLocaleString("zh-CN") }} 至
        {{ new Date(person.suggestedEnd).toLocaleString("zh-CN") }}
      </p>
    </article>
    <el-collapse v-if="data.excluded.length"
      ><el-collapse-item title="查看其他人员未被推荐的原因"
        ><p v-for="person in data.excluded" :key="person.repairerId">
          维修人员 {{ person.repairerId }}：{{
            reasons[person.reason] || person.reason
          }}
        </p></el-collapse-item
      ></el-collapse
    >
  </section>
</template>
