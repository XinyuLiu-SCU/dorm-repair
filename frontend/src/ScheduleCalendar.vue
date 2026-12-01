<script setup>
import { computed, ref } from "vue";
const props = defineProps({
  workers: { type: Array, required: true },
  appointments: { type: Array, required: true },
  startDate: { type: String, required: true },
});
const emit = defineEmits(["select"]);
const view = ref("day");
const dayStart = computed(() => new Date(props.startDate + "T00:00:00"));
const days = computed(() =>
  Array.from({ length: 7 }, (_, index) => {
    const date = new Date(dayStart.value);
    date.setDate(date.getDate() + index);
    return date;
  }),
);
const hours = Array.from({ length: 24 }, (_, hour) => hour);
function intersects(window, date) {
  const end = new Date(date);
  end.setDate(end.getDate() + 1);
  return new Date(window.startAt) < end && new Date(window.endAt) > date;
}
function blocks(worker, date) {
  return props.appointments.filter(
    (a) => a.repairerId === worker.userId && intersects(a, date),
  );
}
function position(window, date) {
  const end = new Date(date);
  end.setDate(end.getDate() + 1);
  const duration = end - date;
  const start = Math.max(new Date(window.startAt) - date, 0);
  const finish = Math.min(new Date(window.endAt) - date, duration);
  return {
    left: (start / duration) * 100 + "%",
    width: Math.max(((finish - start) / duration) * 100, 0.4) + "%",
  };
}
const time = (value) =>
  new Date(value).toLocaleTimeString("zh-CN", {
    hour: "2-digit",
    minute: "2-digit",
  });
const statuses = {
  CONFIRMED: "已确认",
  PROPOSED: "等待学生确认",
  DECLINED: "已拒绝",
  CANCELED: "已取消",
};
</script>
<template>
  <section class="calendar-section">
    <div class="toolbar">
      <h2>预约日历</h2>
      <el-radio-group v-model="view" aria-label="日历视图"
        ><el-radio-button value="day">人员日排程</el-radio-button
        ><el-radio-button value="week">周日历</el-radio-button></el-radio-group
      >
    </div>
    <p class="calendar-legend">
      <span>绿色底纹 · 可用时间</span><span>棕色实块 · 已确认预约</span
      ><span>虚线边框 · 待确认预约</span>
    </p>
    <el-empty v-if="!workers.length" description="暂无可展示的维修人员" />
    <div v-else-if="view === 'day'" class="calendar-scroll">
      <div class="hour-calendar">
        <div class="hour-header">
          <strong>维修人员</strong>
          <div class="hour-axis">
            <span v-for="hour in hours" :key="hour"
              >{{ String(hour).padStart(2, "0") }}:00</span
            >
          </div>
        </div>
        <div v-for="worker in workers" :key="worker.userId" class="hour-row">
          <strong
            >{{ worker.realName || "维修人员 " + worker.userId
            }}<small
              >在办 {{ worker.activeLoad ?? "—" }} / 容量
              {{ worker.capacity }}</small
            ></strong
          >
          <div class="hour-track">
            <div
              v-for="(window, index) in (worker.availability || []).filter(
                (w) => intersects(w, dayStart),
              )"
              :key="'window' + index"
              class="availability-block"
              :style="position(window, dayStart)"
              :title="'可用 ' + time(window.startAt) + '—' + time(window.endAt)"
            />
            <button
              v-for="appointment in blocks(worker, dayStart)"
              :key="appointment.id"
              class="appointment-block"
              :class="{ proposed: appointment.status === 'PROPOSED' }"
              :style="position(appointment, dayStart)"
              :title="
                '工单 ' +
                appointment.orderId +
                ' ' +
                statuses[appointment.status] +
                ' ' +
                time(appointment.startAt) +
                '—' +
                time(appointment.endAt)
              "
              @click="emit('select', appointment)"
            >
              {{ time(appointment.startAt) }} · 工单 {{ appointment.orderId
              }}<br />{{ statuses[appointment.status] }}
            </button>
          </div>
        </div>
      </div>
    </div>
    <div v-else class="calendar-scroll">
      <table class="calendar-week">
        <thead>
          <tr>
            <th>维修人员</th>
            <th v-for="day in days" :key="day.toISOString()">
              {{
                day.toLocaleDateString("zh-CN", {
                  month: "numeric",
                  day: "numeric",
                  weekday: "short",
                })
              }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="worker in workers" :key="worker.userId">
            <th>{{ worker.realName }}</th>
            <td v-for="day in days" :key="day.toISOString()">
              <small v-if="worker.availability?.some((w) => intersects(w, day))"
                >有可用时间</small
              ><button
                v-for="appointment in blocks(worker, day)"
                :key="appointment.id"
                class="week-appointment"
                :class="{ proposed: appointment.status === 'PROPOSED' }"
                @click="emit('select', appointment)"
              >
                {{ time(appointment.startAt) }}—{{ time(appointment.endAt)
                }}<br />工单 {{ appointment.orderId }} ·
                {{ statuses[appointment.status] }}</button
              ><span v-if="!blocks(worker, day).length">暂无预约</span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="!appointments.length && workers.length">
      当前可见的在办工单没有待确认或已确认预约。可用时间已显示，预约需要在工单中提出并确认。
    </p>
  </section>
</template>
