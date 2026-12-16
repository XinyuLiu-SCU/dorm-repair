const extras=require('./extras.js');
const management=require('./management.js');
const resources=require('./resources.js');
const navigation=require('./navigation.js');
const actions={
 REVIEW:[['审核通过','review',{approved:true},'review'],['驳回','review',{approved:false},'reason']],
 ASSIGN:[['派单','assign',{},'assign']],
 PROPOSE_APPOINTMENT:[['安排上门或改期','appointment',{},'appointment']],
 DECIDE_APPOINTMENT:[['同意改期','appointment/decision',{accepted:true},''],['时段不方便','appointment/decision',{accepted:false},'reason']],
 DECLINE_NOTIFIED_APPOINTMENT:[['这个时间不方便','appointment/decision',{accepted:false},'reason']],
 REMIND_APPOINTMENT:[['提醒学生确认','appointment/remind',{},'']],
 START_REPAIR:[['开始维修','start',{},'']],
 SUBMIT_RESULT:[['提交维修结果','result',{},'result']],
 REPORT_EXCEPTION:[['报告异常','exception',{},'exception']],
 HANDLE_EXCEPTION:[['恢复维修','exception/handle',{decision:'RESUME'},'reason'],['重新派单','exception/handle',{decision:'REASSIGN'},'reason']],
 ACCEPT:[['验收通过','acceptance',{accepted:true},''],['申请返工','acceptance',{accepted:false},'reason']],
 EVALUATE:[['评价维修','evaluation',{},'rating']]
};
function confirm(title,content){return new Promise(ok=>wx.showModal({title,content,success:r=>ok(r.confirm),fail:()=>ok(false)}))}
function clean(t){return String(t||'').trim()}
function positive(q){return Number.isFinite(Number(q))&&Number(q)>0&&Number(q)<=100000&&Math.abs(Number(q)*1000-Math.round(Number(q)*1000))<0.000001}
const methods={
 api(path,data,method){return new Promise((resolve,reject)=>wx.request({url:require('./config').base+path,method:method||(data?'POST':'GET'),data,header:{'Content-Type':'application/json',Authorization:'Bearer '+this.token},success:r=>{if(r.statusCode>=200&&r.statusCode<300)return resolve(r.data);let e=new Error(r.statusCode===409?'工单或资料已变化，请刷新详情后重试':r.statusCode===403?'当前账号无权执行此操作':r.statusCode===401?'登录已过期，请退出后重新登录':(r.data&&r.data.message)||'请求失败（'+r.statusCode+'）');e.status=r.statusCode;reject(e)},fail:()=>reject(new Error('无法连接后端，请检查网络和接口地址'))}))},
 async refreshOrder(id){
  const [d,h,records,images]=await Promise.all([this.api('/orders/'+id),this.api('/orders/'+id+'/events?size=100'),this.api('/orders/'+id+'/records?size=100'),this.api('/orders/'+id+'/images')]);
  const a=d.appointments&&d.appointments[0];this.setData({imageFiles:[],imageError:''});
  this.setData({view:'detail',actionForm:null,detail:{...d,timeLabel:this.time(d.createdAt),stageLabel:this.stage(d.stage),location:this.loc(d.snapshot.addressSnapshot||{}),visit:a?this.time(a.startAt)+' 至 '+this.time(a.endAt):'尚未安排',appointmentRows:(d.appointments||[]).map(a=>({...a,timeLabel:this.time(a.startAt)+' 至 '+this.time(a.endAt),statusLabel:({CONFIRMED:'已确认',PROPOSED:'待确认',DECLINED:'已拒绝',EXPIRED:'已过期',CANCELED:'已撤销'})[a.status]||a.status})),actionList:(d.allowedActions||[]).flatMap(code=>actions[code]||[]).map((a,index)=>({label:a[0],path:a[1],values:a[2],form:a[3],index})),history:h.items.map(r=>({...r,timeLabel:this.time(r.createdAt),label:({SUBMITTED:'提交报修',REVIEWED:'管理员审核',ASSIGNED:'分配维修人员',REPAIR_STARTED:'开始维修',RESULT_SUBMITTED:'提交维修结果',ACCEPTED:'验收通过',EXCEPTION_REPORTED:'报告维修异常',EXCEPTION_HANDLED:'处理维修异常',MATERIAL_SUPPLEMENTED:'补充配件信息',APPOINTMENT_PROPOSED:'提出上门安排',APPOINTMENT_NOTIFIED:'通知改期',EVALUATED:'维修评价'})[r.action]||'工单处理记录'})),recordRows:records.items||[],imageRows:images.items||images||[]}});await this.orderPhotos(id,images.items||images||[])
 },
 openOrder(e){return this.run(()=>this.refreshOrder(e.currentTarget.dataset.id))},
 operation(e){const act=this.data.detail.actionList[Number(e.currentTarget.dataset.index)];if(!act)return;
 return this.run(async()=>{
  const form={...act,reason:'',description:'',stars:5,comment:'',candidateIndex:0,classIndex:0,partIndex:0,quantity:1,freePart:false,partName:'',partSpec:'',partUnit:'个',exceptionIndex:0,needsPresence:false,date:'',start:'',end:'',materials:[],candidates:[],classItems:[],parts:[]};
  if(act.form==='assign'){const r=await this.api('/orders/'+this.data.detail.id+'/recommendations');form.candidates=r.candidates.map(c=>({...c,label:c.realName+'　评分 '+Number(c.score).toFixed(1)+'　在手 '+c.activeLoad+' 单',slot:this.time(c.suggestedStart)+' 至 '+this.time(c.suggestedEnd)}));form.candidateLabels=form.candidates.map(c=>c.label)}
  if(act.form==='review'&&this.data.detail.snapshot.itemSnapshot.needsClassification){let r=await this.api('/catalog/admin/items?size=100');form.classItems=r.items.filter(x=>x.enabled);if(this.data.detail.snapshot.facilityId){const f=await this.api('/catalog/admin/facilities/'+this.data.detail.snapshot.facilityId);const type=await this.api('/catalog/admin/facility-types/'+f.facilityTypeId);form.classItems=type.items.filter(x=>x.enabled)}form.classLabels=form.classItems.map(x=>x.name)}
  if(['result','exception'].includes(act.form)){const r=await this.api('/parts');form.parts=r.parts.filter(x=>x.enabled);form.partLabels=form.parts.map(p=>p.name+' '+(p.spec||''));form.materials=(this.data.detail.requestedMaterials||[]).map(m=>form.parts.some(p=>p.id===m.partId&&p.version===m.version)?{...m}:{name:m.name,spec:m.spec,unit:m.unit,quantity:m.quantity});}
  if(act.path==='exception/handle'&&act.values.decision==='RESUME')form.reason='适配材料已备齐，恢复维修';
  this.setData({actionForm:form,error:''});
 })},
 afield(e){const key=e.currentTarget.dataset.key;this.setData({['actionForm.'+key]:e.detail.value})},
 apick(e){this.setData({['actionForm.'+e.currentTarget.dataset.key]:Number(e.detail.value)})},
 aswitch(e){this.setData({['actionForm.'+e.currentTarget.dataset.key]:e.detail.value})},
 cancelAction(){this.setData({actionForm:null})},
 addMaterial(){const f=this.data.actionForm,p=f.parts[f.partIndex];if(!positive(f.quantity))return wx.showToast({title:'数量须为正数且最多三位小数',icon:'none'});let m;if(f.freePart){if(!clean(f.partName)||!clean(f.partUnit))return wx.showToast({title:'请填写配件名称和单位',icon:'none'});m={name:clean(f.partName),spec:clean(f.partSpec),unit:clean(f.partUnit),quantity:Number(f.quantity)}}else{if(!p)return wx.showToast({title:'请选择配件',icon:'none'});m={partId:p.id,version:p.version,name:p.name,spec:p.spec,unit:p.unit,quantity:Number(f.quantity)}}if(f.materials.length>=20)return;this.setData({'actionForm.materials':f.materials.concat([m])})},

 removeMaterial(e){this.setData({'actionForm.materials':this.data.actionForm.materials.filter((_,i)=>i!==Number(e.currentTarget.dataset.index))})},
 async sendAction(){
 return this.run(async()=>{
  const f=this.data.actionForm,d=this.data.detail;if(!f)return;
  let body={version:d.version,...f.values};
  if(f.form==='reason'){if(!clean(f.reason))throw new Error('请填写原因');body.reason=clean(f.reason)}
  if(f.form==='assign'){const c=f.candidates[f.candidateIndex];if(!c)throw new Error('暂无合适的候选人员');body.repairerId=c.repairerId}
  if(f.form==='review'&&d.snapshot.itemSnapshot.needsClassification){const item=f.classItems[f.classIndex];if(!item)throw new Error('请先选择具体项目归类');body.itemId=item.id}
  if(f.form==='rating'){body.stars=Number(f.stars);if(!Number.isInteger(body.stars)||body.stars<1||body.stars>5)throw new Error('评分须为1到5星');if(clean(f.comment))body.comment=clean(f.comment)}
  if(f.form==='appointment'){
   if(!f.date||!f.start||!f.end)throw new Error('请选择上门日期和时段');
   const start=new Date(f.date+'T'+f.start+':00+08:00'),end=new Date(f.date+'T'+f.end+':00+08:00');
   if(!(start>new Date()&&end>start))throw new Error('请安排未来且有效的时段');
   body.startAt=start.toISOString();body.endAt=end.toISOString();body.needsStudentPresence=!!f.needsPresence;
   if(d.stage==='START'&&!clean(f.reason))throw new Error('请填写改期原因');if(clean(f.reason))body.reason=clean(f.reason)
  }
  if(f.form==='result'){if(!clean(f.description))throw new Error('请填写维修结果');body.description=clean(f.description);body.materials=f.materials;if(body.materials.some(m=>!positive(m.quantity)))throw new Error('请检查用料数量')}
  if(f.form==='exception'){
   body.type=['MISSING_MATERIAL','UNABLE_ENTRY','OTHER'][f.exceptionIndex];
   if(body.type==='MISSING_MATERIAL'){
    const p=f.parts[f.partIndex];if(!positive(f.quantity))throw new Error('请填写配件数量');
    if(f.freePart){if(!clean(f.partName)||!clean(f.partUnit))throw new Error('请填写配件名称和单位');body.material={name:clean(f.partName),spec:clean(f.partSpec),unit:clean(f.partUnit),quantity:Number(f.quantity)}}
    else{if(!p)throw new Error('请选择缺少的配件');body.material={partId:p.id,version:p.version,name:p.name,spec:p.spec,unit:p.unit,quantity:Number(f.quantity)};}
   }else if(!clean(f.reason))throw new Error('请说明异常情况');
   if(clean(f.reason))body.reason=clean(f.reason);
  }
  if(!await confirm('确认'+f.label,'此操作会更新工单 #'+d.id+'，网页端和其他角色会同步看到。'))return;
  try{await this.api('/orders/'+d.id+'/'+f.path,body);await this.refreshOrder(d.id);wx.showToast({title:'操作成功',icon:'success'})}
  catch(e){if(e.status===409)await this.refreshOrder(d.id);throw e}
 })},
 async uploadPhoto(path){return new Promise((resolve,reject)=>wx.uploadFile({url:require('./config').base+'/images',filePath:path,name:'file',header:{Authorization:'Bearer '+this.token},success:r=>{try{if(r.statusCode<200||r.statusCode>=300)throw new Error('上传失败');resolve(JSON.parse(r.data))}catch(e){reject(e)}},fail:()=>reject(new Error('图片上传失败，请重试'))}))},
 photo(){wx.chooseMedia({count:Math.max(1,6-(this.data.photos||[]).length),mediaType:['image'],success:r=>this.setData({photos:(this.data.photos||[]).concat(r.tempFiles.map(f=>f.tempFilePath)).slice(0,6)})})},
 saveReport(e){const submit=e.currentTarget.dataset.submit==='yes';return this.run(async()=>{
  if(submit&&!clean(this.data.description))throw new Error('请填写故障描述');
  const isOther=this.data.item===this.data.items.length-1;
  let b={description:clean(this.data.description),timeMode:'WINDOW',unattendedWilling:!!this.data.unattended,imageIds:(this.data.savedImageIds||[]).slice()};
  if(isOther){if(!clean(this.data.other))throw new Error('请填写具体故障名称');b.needsClassification=true;b.customItemName=clean(this.data.other);if(!this.data.facility)b.categoryId=this.data.categories[this.data.cat].id;}
  else{const items=this.data.itemRecords||this.data.facility&&this.data.facility.items||[];const i=items[this.data.item];if(!i)throw new Error('请选择故障项目');b.itemId=i.id;}
  if(this.data.facility){b.facilityId=this.data.facility.id;b.contactName=clean(this.data.contact);b.phone=clean(this.data.phone);if(!b.contactName||!b.phone)throw new Error('请填写联系人和电话')}
  else{const a=this.data.addresses[this.data.addressIndex];if(!a)throw new Error('请先保存报修地址');b.addressId=a.id;}
  const start=new Date(this.data.visitDate+'T'+this.data.visitStart+':00+08:00'),end=new Date(this.data.visitDate+'T'+this.data.visitEnd+':00+08:00');
  if(!this.data.visitDate&&!this.data.visitStart&&!this.data.visitEnd&&!submit){b.timeMode='ANY'}else{if(!this.data.visitDate||!this.data.visitStart||!this.data.visitEnd||!(end>start&&start>new Date()))throw new Error('请选择有效的未来维修时段');b.windowStart=start.toISOString();b.windowEnd=end.toISOString();}
  if(!await confirm(submit?'提交报修':'保存草稿',submit?'提交后管理员可审核、派单。':'将资料保存到当前学生账号。'))return;
  const uploaded=(this.data.uploadedPhotos||{});for(const path of this.data.photos||[]){if(!uploaded[path])uploaded[path]=(await this.uploadPhoto(path)).id;b.imageIds.push(uploaded[path]);this.setData({uploadedPhotos:uploaded})}
  let saved=this.data.savedReport;
  if(!saved){saved=await this.api('/drafts',b);this.setData({savedReport:saved})}
  else{saved=await this.api('/drafts/'+saved.id,{...b,version:saved.version},'PUT');this.setData({savedReport:saved})}
  if(!submit){wx.showToast({title:'草稿已保存'});return}
  const draft=await this.api('/drafts/'+saved.id);
  const result=await this.api('/drafts/'+draft.id+'/submit',{version:draft.version,revisionId:draft.revision.id});
  this.setData({savedReport:null,uploadedPhotos:{},savedImageIds:[],photos:[],description:''});
  await this.refreshOrder(result.id);wx.showToast({title:'报修已提交'});
 })},
 refreshScreen(){return this.run(async()=>{if(this.data.view==='detail')await this.refreshOrder(this.data.detail.id);else await this.loadHome()})},
 noticeRead(e){return this.run(async()=>{await this.api('/messages/read',{kind:e.currentTarget.dataset.kind,id:e.currentTarget.dataset.id});await this.refreshUnread();const n=await this.api('/messages?kind=notice'),m=await this.api('/messages?kind=event');this.setData({notices:n.items.concat(m.items).map(r=>({...r,messageKey:r.kind+':'+r.id,timeLabel:this.time(r.sentAt)})).sort((a,b)=>Date.parse(b.sentAt)-Date.parse(a.sentAt))})})}
};
module.exports=Object.assign(methods,extras,management,resources,navigation);
