<script setup>
import {computed,ref,onMounted,onUnmounted} from "vue";
import {useRouter} from "vue-router";
import {session} from "./session";
import {get,post,explain} from "./v2";
import {ElMessage} from "element-plus";
const router=useRouter();
const admin=session.user.permissions.includes("legacy:admin");
const worker=session.user.permissions.includes("legacy:repairer");
const open=ref(false), tab=ref("event"), page=ref(0), more=ref(false);
const counts=ref({events:0,notices:0}), rows=ref([]), busy=ref(false), error=ref("");
const total=computed(()=>counts.value.events+counts.value.notices);
const draft=ref({title:"",body:"",pinned:false}), writing=ref(false);
const date=t=>new Date(t).toLocaleString("zh-CN",{timeZone:"Asia/Shanghai",dateStyle:"medium",timeStyle:"short"});
let timer, request=0;
async function refresh(){
 const seq=++request;
 const [count,data]=await Promise.all([get("/messages/count"),open.value?get("/messages",{params:{kind:tab.value,page:page.value}}):null]);
 if(seq!==request)return;
 counts.value=count;
 if(data){rows.value=data.items;more.value=data.more}
 error.value="";
}
async function run(job){
 if(busy.value)return;
 busy.value=true;
 try{await job();await refresh()}catch(e){error.value=explain(e)}finally{busy.value=false}
}
function poll(){
 if(!busy.value&&!document.hidden)refresh().catch(e=>error.value=explain(e));
}
onMounted(()=>{poll();timer=setInterval(poll,30000);window.addEventListener("focus",poll)});
onUnmounted(()=>{clearInterval(timer);window.removeEventListener("focus",poll);request++});
function show(kind,n=0){
 if(busy.value)return;
 open.value=true;tab.value=kind;page.value=n;rows.value=[];more.value=false;writing.value=false;
 run(async()=>{});
}
function read(row){
 return row.unread?post("/messages/read",{kind:row.kind,id:row.id}):Promise.resolve();
}
function visit(row){
 run(async()=>{
  await read(row);
  open.value=false;
  await router.push({path:admin?"/admin":worker?"/repairer":"/student",query:{order:row.orderId,notice:row.id}});
 });
}
function publish(){
 if(draft.value.expiresAt && draft.value.expiresAt<=new Date())return ElMessage.warning("有效期请选择未来时间");
 run(async()=>{
  await post("/announcements",draft.value);
  draft.value={title:"",body:"",pinned:false};writing.value=false;page.value=0;
  ElMessage.success("公告已发布");
 });
}
const change=(row,action)=>run(()=>post("/announcements/"+row.id,{action}));
</script>
<template>
 <button class="news-bell" :aria-label="'消息中心，'+total+' 条未读'" @click="show(!counts.events && counts.notices?'notice':'event')">
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 10a7 7 0 0 1 14 0c0 5 2 5 2 7H3c0-2 2-2 2-7M10 20q2 3 4 0M12 2v1"/></svg>
  <span v-if="total">{{total>99?'99+':total}}</span>
 </button>
 <el-drawer v-model="open" append-to-body title="消息中心" size="min(480px,100vw)" class="news-panel">
  <div class="news-tools">
   <el-button link :disabled="busy" @click="show(tab)">刷新</el-button>
   <el-button v-if="tab!=='manage'" link :disabled="!total||busy" @click="run(()=>post('/messages/read',{all:true}))">全部已读</el-button>
   <el-button v-else type="primary" :disabled="busy" @click="writing=!writing">{{writing?'收起':'发布公告'}}</el-button>
  </div>
  <el-tabs :model-value="tab" @tab-change="k=>show(k)">
   <el-tab-pane :label="'业务通知 ('+counts.events+')'" name="event" :disabled="busy"/>
   <el-tab-pane :label="'校园公告 ('+counts.notices+')'" name="notice" :disabled="busy"/>
   <el-tab-pane v-if="admin" label="公告管理" name="manage" :disabled="busy"/>
  </el-tabs>
  <p v-if="error" role="alert">{{error}}</p>
  <form v-if="admin && writing && tab==='manage'" class="news-item" @submit.prevent="publish">
   <el-input v-model.trim="draft.title" placeholder="公告标题" maxlength="80"/>
   <el-input v-model.trim="draft.body" type="textarea" :rows="5" placeholder="公告正文" maxlength="3000" show-word-limit/>
   <el-date-picker v-model="draft.expiresAt" type="datetime" placeholder="到期时间（留空长期有效）"/>
   <el-checkbox v-model="draft.pinned">置顶</el-checkbox>
   <el-button native-type="submit" type="primary" :disabled="busy||!draft.title||!draft.body">确认发布</el-button>
  </form>
  <p v-if="!rows.length && !error && !writing">{{busy?'正在加载…':tab==='event'?'暂无业务通知':'暂无公告'}}</p>
  <article v-for="row in rows" :key="tab+row.id" class="news-item" :class="{unread:row.unread}">
   <strong>{{row.pinned?'置顶 · ':''}}{{row.title}}</strong>
   <small>{{date(row.sentAt)}}{{row.expiresAt?' · 有效至 '+date(row.expiresAt):''}}</small>
   <p>{{row.body}}</p>
   <div class="news-tools">
    <el-button v-if="row.orderId" link type="primary" :disabled="busy" @click="visit(row)">查看工单 →</el-button>
    <el-button v-if="row.unread" link :disabled="busy" @click="run(()=>read(row))">标为已读</el-button>
    <template v-if="tab==='manage'">
     <span v-if="row.withdrawn || row.expired">{{row.withdrawn?'已撤下':'已过期'}}</span>
     <template v-else>
      <el-button link :disabled="busy" @click="change(row,row.pinned?'unpin':'pin')">{{row.pinned?'取消置顶':'置顶'}}</el-button>
      <el-popconfirm title="确认撤下这条公告？" @confirm="change(row,'withdraw')"><template #reference><el-button link :disabled="busy">撤下</el-button></template></el-popconfirm>
     </template>
    </template>
   </div>
  </article>
  <div v-if="page||more" class="news-tools">
   <el-button :disabled="!page||busy" @click="show(tab,page-1)">上一页</el-button>
   <span>第 {{page+1}} 页</span>
   <el-button :disabled="!more||busy" @click="show(tab,page+1)">下一页</el-button>
  </div>
 </el-drawer>
</template>
<style scoped>
.news-bell{margin-left:auto;position:relative;display:grid;place-items:center;width:40px;height:40px;border-radius:50%;background:#e9f1f8;color:#315e80;border:0;box-shadow:3px 4px 10px #25496024,-3px -4px 10px #ffffffa8;cursor:pointer}
.news-bell span{position:absolute;right:-7px;top:-5px;min-width:18px;padding:0 4px;font:600 12px/18px sans-serif;background:#bf4053;color:white;border-radius:16px}
:global(.news-panel.el-drawer){background:#e9f1f8}
.news-tools{display:flex;align-items:center;justify-content:space-between;gap:8px}
.news-item{display:grid;gap:10px;min-width:0;margin:12px 0;padding:18px;border-radius:16px;background:white;color:#203c51;overflow-wrap:anywhere;box-shadow:0 3px 12px #3055770c}
.news-item small{color:#587084}
.news-item p{white-space:pre-wrap;line-height:1.6;margin:0}
.unread strong:before{content:"";display:inline-block;width:8px;height:8px;border-radius:50%;background:#ce4054;margin-right:8px}
</style>
