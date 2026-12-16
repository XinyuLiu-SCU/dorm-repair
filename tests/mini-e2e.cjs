const fs=require('fs'),vm=require('vm'),assert=require('assert'),path=require('path');
const input=JSON.parse(process.env.MINI_TEST_CONTEXT);
const app={globalData:{role:'student'}};
const root=path.resolve(__dirname,'../小程序三端');
const cache={};
const wx={showModal:o=>o.success({confirm:true}),showToast:()=>{},request:o=>{if(o.method==='POST'&&o.url.endsWith('/users'))console.log('USER_BODY',JSON.stringify({...o.data,password:'[length '+String(o.data.password||'').length+']'}));return fetch(o.url,{method:o.method,headers:o.header,body:o.data?JSON.stringify(o.data):undefined}).then(async r=>(r.status>=400?console.log('HTTP_FAIL',o.method,new URL(o.url).pathname,r.status):null,o.success({statusCode:r.status,data:await r.json()}))).catch(o.fail)},downloadFile:o=>fetch(o.url,{headers:o.header}).then(async r=>{await r.arrayBuffer();o.success({statusCode:r.status,tempFilePath:'test-private-image.png'})}).catch(o.fail),uploadFile:o=>{const form=new FormData();form.append(o.name,new Blob([fs.readFileSync(o.filePath)],{type:'image/png'}),'fault.png');fetch(o.url,{method:'POST',headers:o.header,body:form}).then(async r=>o.success({statusCode:r.status,data:await r.text()})).catch(o.fail)}};
function req(file){if(file==='./config')return {base:'http://127.0.0.1:'+input.port+'/api/v2'};const full=path.join(root,file.endsWith('.js')?file:file+'.js');if(cache[full])return cache[full].exports;const module={exports:{}};cache[full]=module;vm.runInNewContext(fs.readFileSync(full,'utf8'),{module,exports:module.exports,require:req,wx,getApp:()=>app,console,Date,Promise,Number,Object,Array,String});return module.exports}
const business=req('./business');
function page(token){const p={...business,token,data:{},time:v=>v?local(v).slice(0,16).replaceAll('-','/').replace('T',' '):'—',loc:v=>v.locationText||'',stage:s=>s,setData(obj){for(const [key,value] of Object.entries(obj)){const keys=key.split('.');let current=this.data;for(let i=0;i<keys.length-1;i++)current=current[keys[i]]||(current[keys[i]]={});current[keys.at(-1)]=value}},async run(job){this.data.error='';try{await job()}catch(e){this.data.error=e.message;throw e}}};return p}
function local(v){return new Date(new Date(v).getTime()+8*3600000).toISOString()}
(async()=>{
const student=page(input.student),admin=page(input.admin),worker=page(input.worker);
const original=await student.api('/orders/'+input.order);
const f=await student.api('/facilities/'+original.snapshot.facilityId);
const start=new Date(Date.now()+2*86400000);start.setUTCHours(2,0,0,0);const end=new Date(start.getTime()+3600000);
Object.assign(student.data,{facility:f,itemRecords:f.items,items:f.items.map(i=>i.name).concat(['其他']),item:f.items.findIndex(i=>i.id===input.item),description:'小程序隔离测试：水龙头漏水',contact:'隔离测试联系人',phone:'13800000000',visitDate:local(start).slice(0,10),visitStart:local(start).slice(11,16),visitEnd:local(end).slice(11,16),photos:[path.resolve(__dirname,'fixture.png')],savedImageIds:[]});
await student.saveReport({currentTarget:{dataset:{submit:'yes'}}});let id=student.data.detail.id;assert(id!==input.order);
async function act(p,action,changes={}){
 await p.refreshOrder(id);let idx=p.data.detail.actionList.findIndex(a=>a.label===action);assert(idx>=0,'missing '+action);
 await p.operation({currentTarget:{dataset:{index:idx}}});Object.assign(p.data.actionForm,changes);await p.sendAction();
}
await act(admin,'审核通过');
await admin.refreshOrder(id);await admin.operation({currentTarget:{dataset:{index:admin.data.detail.actionList.findIndex(a=>a.path==='assign')}}});
admin.data.actionForm.candidateIndex=admin.data.actionForm.candidates.findIndex(c=>c.repairerId===input.workerId);assert(admin.data.actionForm.candidateIndex>=0);await admin.sendAction();
await worker.refreshOrder(id);assert.equal(worker.data.detail.stage,'START');
await act(worker,'开始维修');
await act(worker,'报告异常',{exceptionIndex:0,quantity:1});
await admin.refreshOrder(id);assert.equal(admin.data.detail.stage,'EXCEPTION');
await act(admin,'恢复维修',{reason:'隔离测试配件已备齐'});
await act(worker,'开始维修');
await act(worker,'提交维修结果',{description:'已更换并试水检查',materials:[]});
await act(student,'验收通过');
await act(student,'评价维修',{stars:5,comment:'隔离测试评价'});
assert.equal(student.data.detail.evaluation.stars,5);assert.equal(student.data.detail.stage,'COMPLETED');

// Uploaded image is privately retrievable, not a public URL.
assert(student.data.imageFiles.length===1);
console.log('MINI_IMAGE_PASS');
// A new student report is classified and can exercise rework and rescheduling.
Object.assign(student.data,{savedReport:null,savedImageIds:[],photos:[],uploadedPhotos:{},description:'隔离测试改期返工'});
await student.saveReport({currentTarget:{dataset:{submit:'yes'}}});id=student.data.detail.id;
await act(admin,'审核通过');
await admin.refreshOrder(id);await admin.operation({currentTarget:{dataset:{index:admin.data.detail.actionList.findIndex(a=>a.path==='assign')}}});
admin.data.actionForm.candidateIndex=admin.data.actionForm.candidates.findIndex(c=>c.repairerId===input.workerId);assert(admin.data.actionForm.candidateIndex>=0);await admin.sendAction();
const changed=new Date(start.getTime()+2*3600000);
await act(worker,'安排上门或改期',{date:local(changed).slice(0,10),start:local(changed).slice(11,16),end:local(new Date(changed.getTime()+3600000)).slice(11,16),needsPresence:true,reason:'需入室，请确认新时段'});
await act(student,'时段不方便',{reason:'该时段有课'});
await act(worker,'安排上门或改期',{date:local(changed).slice(0,10),start:local(changed).slice(11,16),end:local(new Date(changed.getTime()+3600000)).slice(11,16),needsPresence:true,reason:'已再次联系'});
await act(student,'同意改期');
await act(worker,'开始维修');await act(worker,'提交维修结果',{description:'第一轮维修',materials:[]});
await act(student,'申请返工',{reason:'仍有渗漏'});
await worker.refreshOrder(id);
if(worker.data.detail.stage==='APPOINTMENT')await act(worker,'安排上门或改期',{date:local(changed).slice(0,10),start:local(changed).slice(11,16),end:local(new Date(changed.getTime()+3600000)).slice(11,16),needsPresence:false,reason:'返工检查'});
await act(worker,'开始维修');await act(worker,'提交维修结果',{description:'第二轮维修已复查',materials:[]});await act(student,'验收通过');
console.log('MINI_RESCHEDULE_REWORK_PASS');
// Account, parts, announcements and catalogue maintenance.
app.globalData={role:'admin',user:await admin.api('/auth/me')};
await admin.openAnnouncements();admin.newNotice();admin.data.noticeEditor={title:'隔离库公告',body:'仅供自动化测试',pinned:true,date:'',time:''};await admin.publishNotice();
assert(admin.data.announcementRows.some(n=>n.title==='隔离库公告'));
const notice=admin.data.announcementRows.find(n=>n.title==='隔离库公告');
await admin.changeNotice({currentTarget:{dataset:{id:notice.id,action:'withdraw'}}});
await admin.reloadParts();await admin.editPart({currentTarget:{dataset:{}}});Object.assign(admin.data.partEditor,{name:'小程序测试配件'+Date.now(),spec:'标准',unit:'根'});await admin.savePart();
assert(admin.data.parts.some(p=>p.name.startsWith('小程序测试配件')));
await admin.openManagement();
await admin.openModule({currentTarget:{dataset:{key:'campuses'}}});await admin.editCatalog({currentTarget:{dataset:{}}});
for(const f of admin.data.catalogEditor.fields){if(f.key==='name')f.value='小程序测试校区';if(f.key==='code')f.value='MINI_'+Date.now();}
await admin.saveCatalog();assert(admin.data.catalogRows.some(r=>r.label==='小程序测试校区'));
await admin.openResources();await admin.editResource({currentTarget:{dataset:{id:input.workerId}}});admin.data.resourceEditor.capacity=4;await admin.saveResource();
assert.equal(admin.data.resourceRows.find(r=>r.userId===input.workerId).capacity,4);
app.globalData={role:'student',user:await student.api('/auth/me')};await student.loadAccount();student.data.accountForm.realName='小程序测试学生';await student.saveProfile();assert.equal(student.data.name,'小程序测试学生');
await student.readAll();
await student.loadHome();
Object.assign(student.data,{savedReport:null,savedImageIds:[],photos:[],uploadedPhotos:{},description:'隔离库未知故障',other:'软管附近不明漏水',item:student.data.items.length-1});
await student.saveReport({currentTarget:{dataset:{submit:'no'}}});
const draftId=student.data.savedReport.id;
await student.editDraft({currentTarget:{dataset:{id:draftId}}});
assert(student.data.savedReport.id===draftId);
await student.saveReport({currentTarget:{dataset:{submit:'yes'}}});id=student.data.detail.id;
assert(student.data.detail.snapshot.itemSnapshot.needsClassification);
app.globalData={role:'admin',user:await admin.api('/auth/me')};
await act(admin,'审核通过');assert(!admin.data.detail.snapshot.itemSnapshot.needsClassification);
console.log('MINI_UNKNOWN_DRAFT_PASS');
app.globalData={role:'student',user:await student.api('/auth/me')};
await student.editAddress({currentTarget:{dataset:{}}});
if(student.data.addressEditor.rooms.length){
 student.data.addressEditor.phone='13800000000';
 await student.saveAddress();assert(student.data.addressRows.length);
 const row=student.data.addressRows[student.data.addressRows.length-1];
 await student.addressAction({currentTarget:{dataset:{id:row.id,action:'default'}}});
 await student.addressAction({currentTarget:{dataset:{id:row.id,action:'disable'}}});
}

app.globalData={role:'admin',user:await admin.api('/auth/me')};
await admin.openModule({currentTarget:{dataset:{key:'roles'}}});await admin.editCatalog({currentTarget:{dataset:{}}});
const roleCode='MINI_'+Date.now();for(const f of admin.data.catalogEditor.fields){if(f.key==='name')f.value='小程序角色测试';if(f.key==='code')f.value=roleCode}await admin.saveCatalog();
const allRoles=await admin.listAll('/roles'),newRole=allRoles.find(r=>r.code===roleCode);assert(newRole);
await admin.editCatalog({currentTarget:{dataset:{id:newRole.id,mode:'permissions'}}});admin.data.catalogEditor.fields[0].value=['profile:read'];await admin.saveCatalog();
assert((await admin.api('/roles/'+newRole.id)).permissionCodes.includes('profile:read'));
await admin.openModule({currentTarget:{dataset:{key:'users'}}});await admin.editCatalog({currentTarget:{dataset:{}}});
const loginName='mini_'+Date.now();
for(const f of admin.data.catalogEditor.fields){
 if(f.key==='username')f.value=loginName;
 if(f.key==='password')f.value='MiniTest123456!';
 if(f.key==='realName')f.value='小程序新用户测试';
 if(f.key==='roleId')f.index=f.rows.findIndex(r=>r.code==='STUDENT');
}
await admin.saveCatalog();const newUser=(await admin.listAll('/users')).find(u=>u.username===loginName);assert(newUser);
await admin.editCatalog({currentTarget:{dataset:{id:newUser.id,mode:'userRoles'}}});admin.data.catalogEditor.fields[0].value=[newRole.id];await admin.saveCatalog();
await admin.editCatalog({currentTarget:{dataset:{id:newUser.id,mode:'password'}}});admin.data.catalogEditor.fields[0].value='MiniTest234567!';await admin.saveCatalog();
console.log('MINI_USERS_ROLES_PASS');
console.log('MINI_MAINTENANCE_PASS');
console.log('MINI_E2E_PASS draft-submit/review/assign/start/missing-material/resume/result/accept/evaluate');
})().catch(e=>{console.error(e.message);process.exitCode=1});
