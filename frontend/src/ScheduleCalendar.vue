<script setup>
import {computed,ref} from 'vue';
const props=defineProps({workers:{type:Array,required:true},appointments:{type:Array,required:true},startDate:{type:String,required:true}});
const emit=defineEmits(['select']);const date=ref(new Date(props.startDate+'T12:00:00'));const selected=ref('');const status=ref('');
const time=v=>new Date(v).toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit'});
function intersects(w,day){const a=new Date(day+'T00:00:00'),b=new Date(a);b.setDate(b.getDate()+1);return new Date(w.startAt)<b&&new Date(w.endAt)>a;}
const dayWorkers=day=>props.workers.filter(w=>(w.availability||[]).some(a=>intersects(a,day)));
const bookings=day=>props.appointments.filter(a=>(!status.value||a.status===status.value)&&intersects(a,day)).sort((a,b)=>new Date(a.startAt)-new Date(b.startAt));
function dayStatus(day) {
  const entries = bookings(day);
  const confirmed = entries.filter(entry => entry.status === 'CONFIRMED').length;
  const pending = entries.filter(entry => entry.status === 'PROPOSED').length;
  return { confirmed, pending, tone: confirmed && pending ? 'mixed' : pending ? 'pending' : confirmed ? 'confirmed' : 'empty' };
}
const selectedWorkers=computed(()=>dayWorkers(selected.value));
function gaps(w){const start=new Date(selected.value+'T00:00:00').getTime(),end=start+86400000;let cursor=start;const result=[];for(const a of (w.availability||[]).filter(a=>intersects(a,selected.value)).sort((a,b)=>new Date(a.startAt)-new Date(b.startAt))){const x=Math.max(start,+new Date(a.startAt)),y=Math.min(end,+new Date(a.endAt));if(x>cursor)result.push(time(cursor)+'—'+time(x));cursor=Math.max(cursor,y);}if(cursor<end)result.push(time(cursor)+'—24:00');return result.join('、')||'无';}
</script>
<template><section class="calendar-section"><div class="toolbar"><h2>工作与预约月历</h2><el-select v-model="status" aria-label="预约状态" style="width:180px"><el-option label="全部预约状态" value=""/><el-option label="已确认" value="CONFIRMED"/><el-option label="待确认" value="PROPOSED"/></el-select></div><p>工作日期根据已登记的可用时间标记；点击日期查看具体时段与预约。只显示当前已加载的工单预约。</p><el-calendar v-model="date"><template #date-cell="{data}"><button class="work-day" :data-tone="dayStatus(data.day).tone" :aria-pressed="data.isSelected" @click="selected=data.day"><strong>{{Number(data.day.slice(-2))}}</strong><span v-if="dayWorkers(data.day).length">工作日 · {{dayWorkers(data.day).length}}人</span><small v-if="dayStatus(data.day).confirmed" class="confirmed-count">已确认 {{dayStatus(data.day).confirmed}} 项</small><small v-if="dayStatus(data.day).pending" class="pending-count">待确认 {{dayStatus(data.day).pending}} 项</small><small v-if="dayStatus(data.day).tone==='empty'">暂无可见预约</small></button></template></el-calendar><el-dialog :model-value="!!selected" :title="selected+' 工作安排'" @close="selected=''" width="min(760px,96vw)"><template v-if="selected"><article v-for="w in selectedWorkers" :key="w.userId" class="day-worker"><h3>{{w.realName}}</h3><p class="nonworking">非维修时段（{{gaps(w)}}）</p><p v-for="(a,i) in (w.availability||[]).filter(a=>intersects(a,selected))" :key="i">可用：{{time(a.startAt)}}—{{time(a.endAt)}}</p></article><el-empty v-if="!selectedWorkers.length" description="当日未登记工作时段"/><h3>预约</h3><el-button v-for="a in bookings(selected)" :key="a.id" class="appointment-choice" @click="emit('select',a)">{{time(a.startAt)}}—{{time(a.endAt)}} · {{a.status==='CONFIRMED'?'已确认':'待确认'}} · 工单 {{a.orderId}}</el-button><p v-if="!bookings(selected).length">当前筛选下没有已加载预约。</p></template></el-dialog></section></template>

<style scoped>
.calendar-section :deep(.el-calendar),
.calendar-section :deep(.el-calendar__header),
.calendar-section :deep(.el-calendar-table td) { background: #fff !important; }
.calendar-section :deep(.el-calendar-table td) { border-color: #dce4ec; }
.calendar-section :deep(.el-calendar-day) { padding: 4px; height: auto; min-height: 88px; }
.work-day { border-radius: 8px; padding: 6px; min-height: 80px; }
.work-day[data-tone="confirmed"] { background: #e4f4ed; }
.work-day[data-tone="pending"] { background: #fff2d5; }
.work-day[data-tone="mixed"] { background: #eee9f9; }
.work-day[aria-pressed="true"], .work-day:focus-visible { outline: 2px solid #356788; outline-offset: -2px; }
.confirmed-count { color: #21604a; }
.pending-count { color: #79500d; }
</style>
