const BASE=require('../../config').base;
Page(Object.assign({
 data:{username:'worker',password:'',signed:false,busy:false,error:'',view:'home',orders:[],tasks:[],page:0,more:false,detail:null,notices:[],stats:null,profile:null,parts:[]},
 onLoad(){const g=getApp().globalData||{};if(g.token&&g.role==='worker'){this.token=g.token;this.setData({role:g.role,signed:true,name:g.user.realName,username:g.user.username||'worker'});this.run(()=>this.loadHome())}},
 field(e){this.setData({[e.currentTarget.dataset.key]:e.detail.value})},
  request(path,data){return new Promise((resolve,reject)=>wx.request({url:BASE+path,method:data?'POST':'GET',data,header:{'Content-Type':'application/json',...(this.token?{Authorization:'Bearer '+this.token}:{})},success:r=>{if(r.statusCode===401){this.token=null;this.setData({signed:false});reject(new Error('请重新登录'))}else if(r.statusCode>=200&&r.statusCode<300)resolve(r.data);else reject(new Error(r.statusCode===403?'当前账号无权查看此设施':'请求失败（'+r.statusCode+'）'))},fail:()=>reject(new Error('无法连接本地服务，请确认18081后端已启动，并在开发工具中关闭合法域名校验。'))}))}, async run(job){if(this.data.busy)return;this.setData({busy:true,error:''});try{await job()}catch(e){this.setData({error:e.message})}finally{this.setData({busy:false})}}, stage(code){return ({REVIEW:'待审核',ASSIGN:'待派单',APPOINTMENT:'时段待协调',START:'待开始维修',WORK:'维修中',EXCEPTION:'异常待协调',ACCEPT:'待验收',COMPLETED:'已完成',REJECTED:'已驳回'})[code]||code},
 time(v){if(!v)return '—';const d=new Date(v);return d.getFullYear()+'/'+String(d.getMonth()+1).padStart(2,'0')+'/'+String(d.getDate()).padStart(2,'0')+' '+String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0')},
 loc(f){const l=f.location||f;return [l.campusName,l.buildingName,l.floorName,l.roomNo,f.publicZone,f.locationText].filter(Boolean).join(' / ')},
 login(){this.run(async()=>{const r=await this.request('/auth/login',{username:this.data.username,password:this.data.password});this.token=r.accessToken;const u=await this.request('/auth/me');if(!(u.permissions||[]).includes('legacy:repairer'))throw new Error('请使用维修员账号登录');this.setData({signed:true,password:'',name:u.realName});await this.loadHome()})},
 mapRows(rows){return rows.map(r=>({...r,id:r.orderId||r.id,stageLabel:this.stage(r.stage),timeLabel:this.time(r.createdAt)}))},
 async loadHome(){
 const [o,t]=await Promise.all([this.request('/orders?size=20&page='+this.data.page),this.request('/workflow/tasks?size=100')]);
 this.setData({orders:this.mapRows(o.items),total:o.total,more:(this.data.page+1)*20<o.total,tasks:this.mapRows(t.items)});
 const p=await this.request('/workers/me');this.setData({profile:{...p,availability:(p.availability||[]).map(r=>({...r,label:this.time(r.startAt)+' 至 '+this.time(r.endAt)}))}});
 },
 navigate(e){const view=e.currentTarget.dataset.view;this.run(async()=>{this.setData({view,detail:null});if(view==='account')await this.loadAccount();
 if(view==='home'||view==='orders'||view==='tasks')await this.loadHome();
 if(view==='messages'){const n=await this.request('/messages?kind=notice');const m=await this.request('/messages?kind=event');this.setData({notices:n.items.concat(m.items).map(r=>({...r,messageKey:r.kind+':'+r.id,timeLabel:this.time(r.sentAt)})).sort((a,b)=>Date.parse(b.sentAt)-Date.parse(a.sentAt))})}
 if(view==='parts'){const p=await this.request('/parts');this.setData({parts:p.parts.map(r=>({...r,used:Object.entries(r.usedTotals||{}).map(([u,n])=>n+' '+u).join('、')||'0',pending:Object.entries(r.pendingTotals||{}).map(([u,n])=>n+' '+u).join('、')||'0'}))})}
 })},
 pager(e){this.run(async()=>{this.setData({page:Math.max(0,this.data.page+Number(e.currentTarget.dataset.step))});await this.loadHome()})},
  openOrder(e){const id=e.currentTarget.dataset.id;this.run(async()=>{const [d,h]=await Promise.all([this.request('/orders/'+id),this.request('/orders/'+id+'/events?size=100')]);const a=d.appointments&&d.appointments[0];this.setData({view:'detail',detail:{...d,timeLabel:this.time(d.createdAt),stageLabel:this.stage(d.stage),location:this.loc(d.snapshot.addressSnapshot||{}),visit:a?this.time(a.startAt)+' 至 '+this.time(a.endAt):'尚未安排',history:h.items.map(r=>({...r,timeLabel:this.time(r.createdAt),label:({SUBMITTED:'提交报修',REVIEWED:'管理员审核',ASSIGNED:'分配维修人员',REPAIR_STARTED:'开始维修',RESULT_SUBMITTED:'提交维修结果',ACCEPTED:'验收通过',EXCEPTION_REPORTED:'报告维修异常',EXCEPTION_HANDLED:'处理维修异常',MATERIAL_SUPPLEMENTED:'补充配件信息',APPOINTMENT_PROPOSED:'提出上门安排',APPOINTMENT_NOTIFIED:'通知改期',EVALUATED:'维修评价'})[r.action]||'工单处理记录'}))}})})},
 logout(){getApp().globalData={};wx.reLaunch({url:'/pages/home/home'})}
},require('../../business')))
