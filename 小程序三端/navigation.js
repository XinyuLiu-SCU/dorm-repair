const stageCodes=['','REVIEW','ASSIGN','APPOINTMENT','START','WORK','EXCEPTION','ACCEPT','COMPLETED','REJECTED'];
const names=['全部阶段','待审核','待派单','时段待协调','待开始维修','维修中','异常待协调','待验收','已完成','已驳回'];
const displayTime=seconds=>seconds==null?'暂无样本':seconds<60?Math.round(seconds)+'秒':seconds<3600?Math.round(seconds/60)+'分钟':(seconds/3600).toFixed(1)+'小时';
module.exports={
 onShow(){if(this.token)this.refreshUnread().catch(()=>{})},
 async refreshUnread(){if(!this.token)return;const c=await this.api('/messages/count');this.setData({unread:Number(c.events||0)+Number(c.notices||0)})},
 async loadHome(){
  const q=['size=20','page='+(this.data.page||0),'oldest='+(!!this.data.oldest)];
  if(this.data.filterFrom)q.push('fromDate='+this.data.filterFrom);
  if(this.data.filterTo)q.push('toDate='+this.data.filterTo);
  if(stageCodes[this.data.stageIndex||0])q.push('stage='+stageCodes[this.data.stageIndex||0]);
  const rows=await this.api('/orders?'+q.join('&'));
  const tasks=await this.api('/workflow/tasks?size=100');
  this.setData({stageLabels:names,orders:rows.items.map(r=>({...r,id:r.orderId||r.id,stageLabel:this.stage(r.stage),timeLabel:this.time(r.createdAt),visitLabel:r.visitAt?this.time(r.visitAt):'尚未安排',waitLabel:r.stageSince?displayTime(Math.max(0,(Date.now()-Date.parse(r.stageSince))/1000)):''})),tasks:tasks.items.map(r=>({...r,id:r.orderId||r.id,stageLabel:this.stage(r.stage),timeLabel:this.time(r.createdAt)})),total:rows.total,more:((this.data.page||0)+1)*20<rows.total});
  const role=getApp().globalData.role;
  await this.refreshUnread();
  if(role==='student'){const [tree,addresses]=await Promise.all([this.api('/catalog/tree'),this.listAll('/addresses')]);const active=addresses.filter(a=>a.enabled);this.setData({categories:tree,categoryNames:tree.map(c=>c.name),addresses:active,addressNames:active.map(a=>this.loc(a)||a.contactName)})}
  if(role==='admin'){await this.fetchStats()}
  if(role==='worker'){const p=await this.api('/workers/me');this.setData({profile:{...p,availability:p.availability.map(a=>({...a,label:this.time(a.startAt)+' 至 '+this.time(a.endAt)}))}})}
 },
 async fetchStats(){let query=[];if(this.data.statsFrom)query.push('fromDate='+this.data.statsFrom);if(this.data.statsTo)query.push('toDate='+this.data.statsTo);const s=await this.api('/statistics'+(query.length?'?'+query.join('&'):''));
 const colors=['#386a9f','#4d8e8c','#9b7ab8','#d4a24c','#789563','#c76475','#739ab1','#a5ae78','#8d98a7'];let pos=0;const stops=[];
 const stages=s.byStage.map((r,i)=>{const pct=s.total?Number(r.count)/s.total*100:0;stops.push(colors[i%colors.length]+' '+pos+'% '+(pos+pct)+'%');pos+=pct;return {...r,label:this.stage(r.stage),color:colors[i%colors.length],percent:pct.toFixed(1)}});
 const metrics=Object.entries({response:'平均响应时长',dispatch:'平均派单时长',repair:'平均每轮维修时长',cycle:'平均处理周期'}).map(([key,label])=>({key,label,value:displayTime(s.timings[key])}));
 this.setData({stats:s,stageCounts:stages,metrics,pie:stops.length?'conic-gradient('+stops.join(',')+')':'#dfe7ee',averageRating:Number(s.ratings.average||0).toFixed(1)});
 },
 filterField(e){this.setData({[e.currentTarget.dataset.key]:e.detail.value})},
 applyFilters(){return this.run(async()=>{if(this.data.filterFrom&&this.data.filterTo&&this.data.filterFrom>this.data.filterTo)throw new Error('开始日期不能晚于结束日期');this.setData({page:0});await this.loadHome()})},
 stageFilter(e){return this.run(async()=>{this.setData({stageIndex:Number(e.detail.value),page:0});await this.loadHome()})},
 resetFilters(){return this.run(async()=>{this.setData({filterFrom:'',filterTo:'',stageIndex:0,page:0});await this.loadHome()})},
 sortOrders(){return this.run(async()=>{this.setData({oldest:!this.data.oldest,page:0});await this.loadHome()})},
 pager(e){return this.run(async()=>{this.setData({page:Math.max(0,(this.data.page||0)+Number(e.currentTarget.dataset.step))});await this.loadHome()})},
 statsFilter(){return this.run(()=>this.fetchStats())},
 browseFacilities(){return this.run(async()=>{const f=await this.listAll('/facilities');this.setData({view:'facilities',facilityRows:f.map(f=>({...f,label:this.loc(f)}))})})},
 selectFacility(e){return this.run(async()=>{const f=await this.api('/facilities/'+e.currentTarget.dataset.id);this.setData({view:'scan',facility:f,location:this.loc(f),items:f.items.map(i=>i.name).concat(['其他']),itemRecords:f.items,item:0,photos:[],savedImageIds:[],savedReport:null,description:''})})}
};
