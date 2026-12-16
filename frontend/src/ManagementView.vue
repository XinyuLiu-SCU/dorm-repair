<script setup>
import { computed, ref, watch, onBeforeUnmount } from "vue";
import { useRoute } from "vue-router";
import { ElMessageBox, ElMessage } from "element-plus";
import { session } from "./session";
import { http } from "./orders";
import { allItems, get, explain } from "./v2";
import {
  modules,
  labels,
  relations,
  moduleDescriptions,
  enumNames,
  permissionNames,
} from "./management";

const route = useRoute();
const module = computed(() =>
  modules.find((m) => m.key === route.params.module),
);
const permissions = computed(() => session.user?.permissions || []);
const rows = ref([]);
const total = ref(0);
const page = ref(1);
const keyword = ref("");
const busy = ref(false);
const error = ref("");
const editor = ref(null);
const form = ref({});
const mode = ref("edit");
const choices = ref({});
const qr = ref("");
const qrUrl = ref("");
const fields = computed(() => {
  if (mode.value === "password") return ["newPassword"];
  if (mode.value === "roles") return ["roleIds"];
  if (mode.value === "permissions") return ["permissionCodes"];
  if (mode.value === "items") return ["itemIds"];
  if (module.value.key === "users" && !editor.value?.id)
    return [
      "username",
      "password",
      "realName",
      "phone",
      "legacyRole",
      "roleIds",
    ];
  if (module.value.key === "roles" && !editor.value?.id)
    return ["code", "name", "permissionCodes"];
  const result = module.value.fields || [];
  return module.value.key === "categories" &&
    editor.value?.id &&
    !editor.value.parentId
    ? result.filter((field) => !["code", "name"].includes(field))
    : result;
});
async function run(job) {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  try {
    await job();
  } catch (e) {
    error.value = explain(e);
    if (e.response?.status === 409) {
      try {
        await load();
      } catch {
        /* keep original conflict */
      }
      error.value +=
        " 已刷新列表，编辑内容保留；请关闭后重新打开核对版本，不会自动覆盖。";
    }
  } finally {
    busy.value = false;
  }
}
async function load() {
  const key = module.value.key;
  const result = await get(module.value.path, {
    params: {
      page: page.value - 1,
      size: 20,
      ...(module.value.key === "users" ? { keyword: keyword.value } : {}),
    },
  });
  if (module.value.key !== key) return;
  if (key === "roles" && permissions.value.includes("permission:read"))
    choices.value.permissions = await allItems("/permissions");
  rows.value = result.items;
  total.value = result.total;
}
watch(
  () => route.params.module,
  () => {
    busy.value = false;
    page.value = 1;
    editor.value = null;
    rows.value = [];
    total.value = 0;
    if (module.value && permissions.value.includes(module.value.permission))
      void run(load);
  },
  { immediate: true },
);
async function edit(row = {}, operation = "edit") {
  await run(async () => {
    mode.value = operation;
    const detail = row.id
      ? module.value.key === "residencies"
        ? { ...row }
        : await get(module.value.path + "/" + row.id)
      : {};
    editor.value = detail;
    form.value = {
      enabled: true,
      sortOrder: 0,
      kind: "PRIVATE",
      status: "ACTIVE",
      legacyRole: "STUDENT",
      roleIds: [],
      permissionCodes: [],
      ...detail,
    };
    for (const key of ["validFrom", "validTo"]) {
      if (form.value[key]) {
        const date = new Date(form.value[key]);
        form.value[key] = new Date(
          date.getTime() - date.getTimezoneOffset() * 60000,
        )
          .toISOString()
          .slice(0, 19);
      }
    }
    form.value.roleIds = detail.roles?.map((r) => r.id) || [];
    const required = new Set(
      fields.value.map((f) => relations[f]).filter(Boolean),
    );
    // Select only datasets the current account is allowed to manage.
    for (const key of required) {
      const target = modules.find((m) => m.key === key);
      if (permissions.value.includes(target.permission))
        choices.value[key] = await allItems(target.path);
    }
    if (permissions.value.includes("role:manage"))
      choices.value.roles = await allItems("/roles");
    if (permissions.value.includes("permission:read"))
      choices.value.permissions = await allItems("/permissions");
    if (operation === "items" && permissions.value.includes("category:write"))
      choices.value.items = await allItems("/catalog/admin/items");
    editor.value = detail;
  });
}
async function save() {
  await run(async () => {
    const base =
      module.value.path + (editor.value.id ? "/" + editor.value.id : "");
    const suffix =
      {
        password: "/reset-password",
        roles: "/roles",
        permissions: "/permissions",
        items: "/items",
      }[mode.value] || "";
    const body = Object.fromEntries(
      fields.value
        .filter(
          (key) =>
            form.value[key] !== undefined &&
            (form.value[key] !== "" || ["phone", "validTo"].includes(key)),
        )
        .map((key) => [
          key,
          ["validFrom", "validTo"].includes(key)
            ? form.value[key]
              ? new Date(form.value[key]).toISOString()
              : null
            : form.value[key],
        ]),
    );
    if (body.phone === "") body.phone = null;
    if (module.value.key === "facilities" && body.publicZone === null)
      delete body.publicZone;
    const required =
      module.value.key === "users"
        ? editor.value.id
          ? ["realName"]
          : ["username", "password", "realName"]
        : module.value.key === "residencies"
          ? ["userId", "roomId", "validFrom"]
          : module.value.key === "facilities"
            ? ["name", "assetNo", "facilityTypeId", "buildingId"]
            : module.value.key === "items"
              ? ["name", "code", "categoryId", "estimatedMinutes"]
              : module.value.key === "buildings"
                ? ["name", "code", "campusId"]
                : module.value.key === "floors"
                  ? ["name", "buildingId", "floorNo"]
                  : module.value.key === "rooms"
                    ? ["name", "floorId", "roomNo", "kind"]
                    : fields.value.filter((field) =>
                        ["name", "code"].includes(field),
                      );
    if (mode.value === "edit") {
      const missing = required.filter(
        (key) =>
          body[key] === undefined ||
          body[key] === null ||
          String(body[key]).trim() === "",
      );
      if (missing.length)
        throw new Error(
          "请填写：" + missing.map((key) => labels[key] || key).join("、"),
        );
      if (
        module.value.key === "facilities" &&
        !body.roomId &&
        !body.publicZone?.trim()
      )
        throw new Error("请选择设施所在房间，或填写公共区域位置。");
    }
    if (editor.value.id) body.version = editor.value.version;
    const method = ["roles", "permissions", "items"].includes(mode.value)
      ? "put"
      : mode.value === "password" || !editor.value.id
        ? "post"
        : "patch";
    await http[method]("/v2" + base + suffix, body);
    editor.value = null;
    await load();
    ElMessage.success("已保存");
  });
}
async function toggle(row) {
  try {
    await ElMessageBox.confirm(
      "确认" +
        (row.enabled ? "停用" : "启用") +
        "该记录？相关账号可能需要重新登录。",
      "确认操作",
      { type: "warning" },
    );
  } catch {
    return;
  }
  await run(async () => {
    await http.post(
      "/v2" +
        module.value.path +
        "/" +
        row.id +
        (row.enabled ? "/disable" : "/enable"),
      { version: row.version },
    );
    await load();
  });
}
onBeforeUnmount(() => {
  if (qrUrl.value) URL.revokeObjectURL(qrUrl.value);
});
async function showQr(row) {
  await run(async () => {
    const base = "/catalog/admin/facilities/" + row.id;
    qr.value = (await get(base + "/qr")).payload;
    const blob = await get(base + "/qr.png", { responseType: "blob" });
    if (qrUrl.value) URL.revokeObjectURL(qrUrl.value);
    qrUrl.value = URL.createObjectURL(blob);
  });
}
</script>

<template>
  <header class="workspace-hero">
    <div>
      <h1>{{ module?.title || "管理中心" }}</h1>
      <p>{{ moduleDescriptions[module?.key] }}</p>
    </div>
  </header>
  <el-alert v-if="error" :title="error" type="error" :closable="false" />
  <section
    v-if="module && permissions.includes(module.permission)"
    class="panel"
  >
    <div class="toolbar">
      <h2>{{ module.title }}</h2>
      <el-input
        v-if="module.key === 'users'"
        v-model="keyword"
        placeholder="搜索账号或姓名"
        clearable
        @keyup.enter="
          page = 1;
          run(load);
        "
      />
      <el-button :loading="busy" @click="run(load)">刷新</el-button>
      <el-button
        v-if="
          !module.readonly && module.key !== 'categories' &&
          (module.key !== 'users' || permissions.includes('role:manage'))
        "
        type="primary"
        @click="edit()"
        >新增</el-button
      >
    </div>
    <div v-if="module.key === 'roles' && rows.length" class="permission-matrix">
      <h3>角色权限矩阵</h3>
      <p>对比当前页角色的授权范围，使用下方“配置权限”调整。</p>
      <table>
        <thead>
          <tr>
            <th scope="col">权限</th>
            <th v-for="role in rows" :key="role.id" scope="col">
              {{ role.name }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="code in [
              ...new Set(
                choices.permissions?.map((permission) => permission.code) ||
                  rows.flatMap((role) => role.permissionCodes || []),
              ),
            ].sort()"
            :key="code"
          >
            <th scope="row" :title="code">
              {{ permissionNames[code] || code }}
            </th>
            <td v-for="role in rows" :key="role.id">
              {{ role.permissionCodes?.includes(code) ? "✓" : "—" }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <el-alert
      v-if="!busy && !error && !total && !module.readonly"
      :title="
        module.key === 'facilities'
          ? '尚未登记设施。先维护设施类型和位置，再点击新增登记具体设施。'
          : '暂无记录。点击新增创建' + module.title + '资料。'
      "
      type="info"
      :closable="false"
    />
    <el-table v-loading="busy" :data="rows" empty-text="暂无记录">
      <template v-if="module.key.includes('residenc')">
        <el-table-column v-if="module.key==='residencies'" prop="studentName" label="学生姓名" />
        <el-table-column prop="campusName" label="校区" />
        <el-table-column prop="buildingName" label="楼栋" />
        <el-table-column prop="floorName" label="楼层" />
        <el-table-column prop="roomNo" label="房间号" />
      </template>
      <el-table-column v-else prop="id" label="编号" width="90" />
      <el-table-column
        v-if="!module.key.includes('residenc')"
        :prop="
          module.key === 'users'
            ? 'realName'
            : module.key === 'audit'
              ? 'action'
              : 'name'
        "
        :label="
          module.key === 'audit'
            ? '操作内容'
            : module.key === 'users'
              ? '姓名'
              : '名称'
        "
        min-width="150"
      />
      <el-table-column
        v-if="module.key === 'users'"
        prop="username"
        label="账号"
      />
      <el-table-column
        v-if="module.key === 'audit'"
        prop="createdAt"
        label="发生时间"
      />
      <el-table-column
        v-if="module.key === 'audit'"
        prop="targetType"
        label="对象"
      />
      <el-table-column
        v-if="module.key === 'facilities'"
        prop="assetNo"
        label="资产编号"
      />
      <el-table-column v-if="module.key !== 'audit'" label="状态"
        ><template #default="{ row }"
          ><el-tag>{{
            enumNames[row.status] ||
            row.status ||
            (module.key==='residencies' ? (row.enabled ? "有效" : "已撤销") : (row.enabled ? "启用" : "停用"))
          }}</el-tag></template
        ></el-table-column
      >
      <el-table-column v-if="!module.readonly" label="操作" min-width="260"
        ><template #default="{ row }">
          <el-button link @click="edit(row)">编辑</el-button>
          <template v-if="['users', 'roles'].includes(module.key)">
            <el-button link @click="toggle(row)">{{
              row.enabled ? "停用" : "启用"
            }}</el-button>
            <el-button
              v-if="module.key === 'users'"
              link
              @click="edit(row, 'password')"
              >重置密码</el-button
            >
            <el-button
              v-if="
                module.key === 'users' && permissions.includes('role:manage')
              "
              link
              @click="edit(row, 'roles')"
              >分配角色</el-button
            >
            <el-button
              v-if="
                module.key === 'roles' &&
                permissions.includes('permission:read')
              "
              link
              @click="edit(row, 'permissions')"
              >配置权限</el-button
            >
          </template>
          <el-button
            v-if="
              module.key === 'facility-types' &&
              permissions.includes('category:write')
            "
            link
            @click="edit(row, 'items')"
            >绑定维修项目</el-button
          >
          <el-button
            v-if="module.key === 'facilities'"
            link
            @click="showQr(row)"
            >设施二维码</el-button
          >
        </template></el-table-column
      >
    </el-table>
    <el-pagination
      v-model:current-page="page"
      :total="total"
      :page-size="20"
      layout="total, prev, pager, next"
      @current-change="run(load)"
    />
  </section>
  <el-empty v-else description="当前账号没有此页面的访问权限" />
  <el-dialog
    :model-value="!!editor"
    :title="module?.title"
    width="min(620px, 94vw)"
    :close-on-click-modal="false"
    @close="editor = null"
  >
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-form label-position="top" @submit.prevent="save">
      <el-form-item
        v-for="field in fields"
        :key="field"
        :label="labels[field] || (field === 'itemIds' ? '可报修项目' : field)"
      >
        <input
          v-if="['validFrom', 'validTo'].includes(field)"
          v-model="form[field]"
          type="datetime-local"
          step="1"
        />
        <el-switch
          v-else-if="['enabled', 'isQuick'].includes(field)"
          v-model="form[field]"
        />
        <el-input-number
          v-else-if="
            ['sortOrder', 'estimatedMinutes', 'floorNo'].includes(field)
          "
          v-model="form[field]"
        />
        <el-select
          v-else-if="relations[field]"
          v-model="form[field]"
          clearable
          filterable
          ><el-option
            v-for="option in choices[relations[field]] || []"
            :key="option.id"
            :value="option.id"
            :label="option.name"
        /></el-select>
        <el-select
          v-else-if="['roleIds', 'permissionCodes', 'itemIds'].includes(field)"
          v-model="form[field]"
          multiple
          filterable
        >
          <el-option
            v-for="option in choices[
              field === 'roleIds'
                ? 'roles'
                : field === 'itemIds'
                  ? 'items'
                  : 'permissions'
            ] || []"
            :key="option.id || option.code"
            :label="permissionNames[option.code] || option.name || option.code"
            :value="field === 'permissionCodes' ? option.code : option.id"
          />
        </el-select>
        <el-select
          v-else-if="['kind', 'status', 'legacyRole'].includes(field)"
          v-model="form[field]"
          ><el-option
            v-for="value in field === 'kind'
              ? ['PRIVATE', 'PUBLIC']
              : field === 'status'
                ? ['ACTIVE', 'MAINTENANCE', 'DISABLED']
                : ['STUDENT', 'REPAIRER', 'ADMIN']"
            :key="value"
            :value="value"
            :label="enumNames[value] || value"
        /></el-select>
        <el-input
          v-else
          v-model="form[field]"
          :type="field.toLowerCase().includes('password') ? 'password' : 'text'"
          :show-password="field.toLowerCase().includes('password')"
        />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy"
        >保存</el-button
      ><el-button @click="editor = null">取消</el-button>
    </el-form>
  </el-dialog>
  <el-dialog
    :model-value="!!qr"
    title="设施图纸 · 二维码"
    class="blueprint-dialog"
    @close="qr = ''"
    ><img :src="qrUrl" alt="设施二维码" width="240" />
    <p>{{ qr }}</p></el-dialog
  >
</template>
