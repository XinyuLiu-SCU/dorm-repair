const confirm=(title,content)=>new Promise(ok=>wx.showModal({title,content,success:r=>ok(r.confirm),fail:()=>ok(false)}));
const localDate=v=>new Date(new Date(v).getTime()+8*3600000).toISOString();
module.exports={
 openResources(){return this.run(async()=>{const self=getApp().globalData.role==='worker';const rows=self?[await this.api('/workers/me')]:await this.listAll('/workers');const buildings=self?[]:await this.listAll('/catalog/admin/buildings');const items=self?[]:await this.listAll('/catalog/admin/items');const categories=await this.api('/catalog/tree');this.setData({canManageUsers:((getApp().globalData.user||{}).permissions||[]).includes('user:manage'),view:'resources',resourceRows:rows.map(r=>({...r,name:r.realName||this.data.name,skillsCount:r.skills.length})),resourceBuildings:buildings,resourceItems:items,resourceCategories:categories,calendarOffset:0});await this.makeCalendar()})},
 async makeCalendar(){let now=new Date();let month=new Date(now.getFullYear(),now.getMonth()+(this.data.calendarOffset||0),1);const cells=[];const days=new Date(month.getFullYear(),month.getMonth()+1,0).getDate();for(let i=0;i<month.getDay();i++)cells.push({empty:true,key:'e'+i});for(let day=1;day<=days;day++){const key=month.getFullYear()+'-'+String(month.getMonth()+1).padStart(2,'0')+'-'+String(day).padStart(2,'0');const count=(this.data.resourceRows||[]).filter(r=>(r.availability||[]).some(a=>localDate(a.startAt).slice(0,10)<=key&&localDate(a.endAt).slice(0,10)>=key)).length;cells.push({day,key,count,empty:false})}this.setData({calendarLabel:month.getFullYear()+'年'+(month.getMonth()+1)+'月',calendarCells:cells})},
 month(e){return this.run(async()=>{this.setData({calendarOffset:(this.data.calendarOffset||0)+Number(e.currentTarget.dataset.step)});await this.makeCalendar()})},
 calendarDay(e){const key=e.currentTarget.dataset.key;if(!key||key[0]==='e')return;
 return this.run(async()=>{
 this.setData({selectedCalendar:key,dayAvailability:this.data.resourceRows.flatMap(r=>(r.availability||[]).filter(a=>localDate(a.startAt).slice(0,10)<=key&&localDate(a.endAt).slice(0,10)>=key).map(a=>({name:r.name,label:this.time(a.startAt)+' 至 '+this.time(a.endAt)}))),dayBookings:[],bookingFilter:0});
 const rows=await this.listAll('/orders');
 const active=rows.filter(o=>['START','APPOINTMENT','WORK','EXCEPTION'].includes(o.stage)&&o.repairerId);
 const bookings=[];
 for(const row of active){
 const order=await this.api('/orders/'+row.id);
 for(const a of order.appointments||[]){if(!['CONFIRMED','PROPOSED'].includes(a.status)||localDate(a.startAt).slice(0,10)!==key)continue;
 bookings.push({id:a.id,orderId:order.id,title:row.title,worker:order.repairerName||'待分配',label:this.time(a.startAt)+' 至 '+this.time(a.endAt),status:a.status,statusLabel:a.status==='CONFIRMED'?'已确认':'待确认'});
 }
 }
 bookings.sort((a,b)=>a.label.localeCompare(b.label));
 this.setData({allDayBookings:bookings,dayBookings:bookings,bookingLabels:['全部预约','已确认','待确认']});
 })
 },
 bookingFilter(e){const filter=Number(e.detail.value);this.setData({bookingFilter:filter,dayBookings:(this.data.allDayBookings||[]).filter(b=>!filter||b.status===(filter===1?'CONFIRMED':'PROPOSED'))})},

 editResource(e){return this.run(async()=>{
 const self=getApp().globalData.role==='worker',id=e.currentTarget.dataset.id;
 let r=this.data.resourceRows.find(r=>r.userId===id);
 if(!r){const users=await this.listAll('/users');this.setData({newWorkerUsers:users.filter(u=>u.enabled),newWorkerNames:users.filter(u=>u.enabled).map(u=>u.realName||u.username),newWorkerIndex:0});r={version:0,skills:[],availability:[],capacity:3}}
 this.setData({resourceEditor:{...r,self,buildingIndex:Math.max(0,this.data.resourceBuildings.findIndex(b=>b.id===r.baseBuildingId)),buildings:this.data.resourceBuildings.map(b=>b.name),skillNames:this.data.resourceItems.map(i=>i.name),itemIndex:0,level:3,capacity:r.capacity,skills:r.skills.map(s=>({...s,name:(this.data.resourceItems.find(i=>i.id===s.itemId)||{}).name||'已配置技能'})),windows:r.availability.map(a=>({date:localDate(a.startAt).slice(0,10),endDate:localDate(a.endAt).slice(0,10),start:localDate(a.startAt).slice(11,16),end:localDate(a.endAt).slice(11,16)}))}});
 })},
 resourceField(e){this.setData({['resourceEditor.'+e.currentTarget.dataset.key]:e.detail.value})},
 resourcePick(e){this.setData({['resourceEditor.'+e.currentTarget.dataset.key]:Number(e.detail.value)})},
 chooseWorker(e){this.setData({newWorkerIndex:Number(e.detail.value)})},
 skillAdd(){const f=this.data.resourceEditor,item=this.data.resourceItems[f.itemIndex];if(!item)return;if(f.skills.some(s=>s.itemId===item.id))return wx.showToast({title:'该技能已存在',icon:'none'});this.setData({'resourceEditor.skills':f.skills.concat([{itemId:item.id,name:item.name,level:Number(f.level)||3}])})},
 skillRemove(e){this.setData({'resourceEditor.skills':this.data.resourceEditor.skills.filter((_,i)=>i!==Number(e.currentTarget.dataset.index))})},
 addWindow(){this.setData({'resourceEditor.windows':this.data.resourceEditor.windows.concat([{date:'',endDate:'',start:'08:00',end:'18:00'}])})},
 removeWindow(e){this.setData({'resourceEditor.windows':this.data.resourceEditor.windows.filter((_,i)=>i!==Number(e.currentTarget.dataset.index))})},
 windowField(e){this.setData({['resourceEditor.windows['+Number(e.currentTarget.dataset.index)+'].'+e.currentTarget.dataset.key]:e.detail.value})},
 cancelResource(){this.setData({resourceEditor:null})},
 saveResource(){return this.run(async()=>{
 const f=this.data.resourceEditor,availability=f.windows.map(w=>{const a=new Date(w.date+'T'+w.start+':00+08:00'),b=new Date((w.endDate||w.date)+'T'+w.end+':00+08:00');if(!w.date||!(b>a))throw new Error('可用时段起止时间不正确');return {startAt:a.toISOString(),endAt:b.toISOString()}});
 for(let i=0;i<availability.length;i++)for(let j=0;j<i;j++)if(availability[i].startAt<availability[j].endAt&&availability[j].startAt<availability[i].endAt)throw new Error('可用时段存在重叠');
 const body={version:f.version,availability};
 if(!f.self){body.capacity=Number(f.capacity);if(!Number.isInteger(body.capacity)||body.capacity<1||body.capacity>20)throw new Error('并行任务上限应为1至20');body.skills=f.skills.map(s=>({itemId:s.itemId,level:Number(s.level)}));if(body.skills.some(s=>s.level<1||s.level>5))throw new Error('熟练度须为1至5');const b=this.data.resourceBuildings[f.buildingIndex];if(b)body.baseBuildingId=b.id;}
 let id=f.userId;if(!id&&!f.self){const u=this.data.newWorkerUsers[this.data.newWorkerIndex];if(!u)throw new Error('请选择维修账号');id=u.id;}
 if(!await confirm('保存维修资源','技能和排班会影响后续推荐派单。'))return;
 await this.api(f.self?'/workers/me/availability':'/workers/'+id,body,'PUT');this.setData({resourceEditor:null});
 const rows=f.self?[await this.api('/workers/me')]:await this.listAll('/workers');
 this.setData({resourceRows:rows.map(r=>({...r,name:r.realName||this.data.name,skillsCount:r.skills.length}))});await this.makeCalendar();wx.showToast({title:'已保存'});
 })}
};
