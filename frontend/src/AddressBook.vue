<script setup>
import { onMounted, ref } from "vue";
import { allItems, get, post, explain } from "./v2";
import { http } from "./orders";
import V2AddressForm from "./V2AddressForm.vue";
const rows = ref([]),
  editing = ref(null),
  adding = ref(false),
  error = ref(""),
  busy = ref(false);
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
  rows.value = await allItems("/addresses");
}
async function action(row, operation) {
  await run(async () => {
    const current = await get("/addresses/" + row.id);
    await post("/addresses/" + row.id + "/" + operation, {
      version: current.version,
    });
    await load();
  });
}
async function save() {
  await run(async () => {
    const f = editing.value;
    await http.patch("/v2/addresses/" + f.id, {
      version: f.version,
      roomId: f.roomId,
      contactName: f.contactName,
      phone: f.phone,
      locationText: f.locationText || "",
      enabled: f.enabled,
    });
    editing.value = null;
    await load();
  });
}
onMounted(() => run(load));
</script>
<template>
  <section class="panel" v-loading="busy">
    <div class="toolbar">
      <h2>我的地址</h2>
      <el-button @click="adding = true">新增地址</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <V2AddressForm
      v-if="adding"
      @saved="
        adding = false;
        run(load);
      "
      @cancel="adding = false"
    />
    <el-table :data="rows" empty-text="暂无保存的地址"
      ><el-table-column prop="contactName" label="联系人" /><el-table-column
        prop="phone"
        label="电话"
      /><el-table-column prop="locationText" label="地址备注" /><el-table-column
        label="状态"
        ><template #default="{ row }">{{
          row.enabled ? (row.isDefault ? "默认地址" : "启用") : "已停用"
        }}</template></el-table-column
      ><el-table-column label="操作" min-width="210"
        ><template #default="{ row }"
          ><el-button
            link
            @click="
              run(async () => {
                editing = await get('/addresses/' + row.id);
              })
            "
            >编辑</el-button
          ><el-button
            v-if="row.enabled && !row.isDefault"
            link
            @click="action(row, 'default')"
            >设为默认</el-button
          ><el-popconfirm
            v-if="row.enabled"
            title="确认停用此地址？"
            @confirm="action(row, 'disable')"
            ><template #reference
              ><el-button link>停用</el-button></template
            ></el-popconfirm
          ></template
        ></el-table-column
      ></el-table
    >
  </section>
  <el-dialog :model-value="!!editing" title="编辑地址" @close="editing = null"
    ><el-form v-if="editing" label-position="top" @submit.prevent="save"
      ><el-form-item label="房间编号"
        ><el-input v-model="editing.roomId" required /></el-form-item
      ><el-form-item label="联系人"
        ><el-input v-model="editing.contactName" required /></el-form-item
      ><el-form-item label="电话"
        ><el-input v-model="editing.phone" required /></el-form-item
      ><el-form-item label="地址备注"
        ><el-input v-model="editing.locationText" /></el-form-item
      ><el-form-item label="启用"
        ><el-switch v-model="editing.enabled" /></el-form-item
      ><el-button type="primary" native-type="submit" :loading="busy"
        >保存</el-button
      ></el-form
    ></el-dialog
  >
</template>
