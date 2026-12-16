const cfg=require('./catalog-config');
const prompt=(title,text)=>new Promise(ok=>wx.showModal({title,content:text,success:r=>ok(r.confirm),fail:()=>ok(false)}));
const chooseName=r=>r.realName||r.name||r.roomNo||r.username||r.id;
module.exports={
 openManagement(){this.setData({view:'management',manageModules:cfg.modules.filter(m=>(getApp().globalData.user.permissions||[]).includes(m.permission))})},
 openModule(e){return this.run(async()=>{const mod=cfg.modules.find(m=>m.key===e.currentTarget.dataset.key);if(!mod)throw new Error('资料不存在');this.setData({view:'catalog',catalogModule:mod,catalogPage:0,catalogEditor:null});await this.reloadCatalog()})},
 async reloadCatalog(){const m=this.data.catalogModule,r=await this.api(m.path+'?size=20&page='+this.data.catalogPage);this.setData({catalogRows:r.items.map(x=>({...x,label:chooseName(x),extra:x.description||x.phone||x.assetNo||x.code||'',dateLabel:this.time(x.createdAt)})),catalogMore:(this.data.catalogPage+1)*20<r.total})},
 catalogPage(e){return this.run(async()=>{this.setData({catalogPage:Math.max(0,this.data.catalogPage+Number(e.currentTarget.dataset.step))});await this.reloadCatalog()})},
 editCatalog(e){return this.run(async()=>{
 const m=this.data.catalogModule,id=e.currentTarget.dataset.id;
 const record=id?await this.api(m.path+'/'+id):{};
 let fields=[...(m.fields||[])];let mode=e.currentTarget.dataset.mode||'edit';
 if(m.key==='categories')fields=fields.filter(f=>!['code','name'].includes(f));
 if(m.key==='users'&&!id)fields=['username','password','realName','phone','legacyRole','roleId'];
 if(m.key==='roles'&&!id)fields=['code','name'];
 if(mode==='password')fields=['newPassword'];
 if(mode==='userRoles')fields=['roleIds'];
 if(mode==='permissions')fields=['permissionCodes'];
 if(mode==='bind')fields=['itemIds'];
 const options=[];
 for(const key of fields){
 let o={key,label:cfg.labels[key]||({newPassword:'新密码',roleId:'登录角色',legacyRole:'业务身份',roleIds:'角色',permissionCodes:'权限',itemIds:'可报修项目'})[key]||key,value:record[key]??(['enabled'].includes(key)?true:key==='sortOrder'?0:key==='estimatedMinutes'?30:''),type:'text'};
 if(['enabled','isQuick'].includes(key))o.type='boolean';
 else if(['sortOrder','estimatedMinutes','floorNo'].includes(key))o.type='number';
 else if(key==='legacyRole'){o.type='select';o.rows=[{id:'STUDENT',name:'学生'},{id:'REPAIRER',name:'维修员'},{id:'ADMIN',name:'管理员'}]}
 else if(key==='kind'){o.type='select';o.rows=[{id:'PRIVATE',name:'宿舍房间'},{id:'PUBLIC',name:'公共房间'}]}
 else if(key==='status'){o.type='select';o.rows=['ACTIVE','INACTIVE','RETIRED'].map(id=>({id,name:{ACTIVE:'启用',INACTIVE:'停用',RETIRED:'报废'}[id]}))}
 else if(['roleIds','permissionCodes','itemIds'].includes(key)){
 o.type='multi';let rows;
 if(key==='roleIds')rows=await this.listAll('/roles');
 else if(key==='itemIds')rows=await this.listAll('/catalog/admin/items');
 else{rows=await this.listAll('/permissions');}
 const selected=key==='roleIds'?(record.roles||[]).map(r=>r.id):key==='permissionCodes'?record.permissionCodes||(record.permissions||[]).map(r=>typeof r==='string'?r:r.code):record.itemIds||[];
 o.rows=rows.map(r=>({id:key==='permissionCodes'?r.code:r.id,label:key==='permissionCodes'?(cfg.permissionNames[r.code]||r.description||r.code):chooseName(r),checked:selected.includes(key==='permissionCodes'?r.code:r.id)}));o.value=selected;
 }
 else if(key.endsWith('Id')){
 o.type='select';const relation=key==='roleId'?'roles':cfg.relations[key];
 const target=cfg.modules.find(x=>x.key===relation);
 o.rows=target?await this.listAll(target.path):[];
 if(['floorId','roomId'].includes(key))o.rows=[{id:'',name:'未指定'}].concat(o.rows);
 }
 if(o.type==='select'){o.names=o.rows.map(chooseName);o.index=Math.max(0,o.rows.findIndex(r=>r.id===o.value));}
 if(key==='validFrom'||key==='validTo'){o.type='date';o.value=o.value?this.time(o.value).slice(0,10).replaceAll('/','-'):''}
 options.push(o);
 }
 this.setData({catalogEditor:{id:record.id,version:record.version,mode,fields:options,title:m.title}});
 })},
 catalogField(e){const index=Number(e.currentTarget.dataset.index);this.setData({['catalogEditor.fields['+index+'].value']:e.detail.value})},
 catalogSelect(e){this.setData({['catalogEditor.fields['+Number(e.currentTarget.dataset.index)+'].index']:Number(e.detail.value)})},
 catalogMulti(e){this.setData({['catalogEditor.fields['+Number(e.currentTarget.dataset.index)+'].value']:e.detail.value})},
 cancelCatalog(){this.setData({catalogEditor:null})},
 saveCatalog(){return this.run(async()=>{
 const f=this.data.catalogEditor,m=this.data.catalogModule;let b={...(f.id?{version:f.version}:{})};
 for(const field of f.fields){
 let v=field.type==='select'?(field.rows[field.index]||{}).id:field.value;
 if(field.type==='number'){if(v===''||!Number.isInteger(Number(v)))throw new Error('请填写有效的'+field.label);v=Number(v)}
 if(field.type==='text')v=String(v||'').trim();
 if(field.type==='date'){if(!v){if(field.key==='validTo')continue;throw new Error('请选择日期')}v=v+'T00:00:00+08:00'}
 if(v!==undefined&&(v!==''||['phone','publicZone'].includes(field.key)))b[field.key]=v;
 }
 if(b.password&&(Array.from(b.password).length<12||encodeURIComponent(b.password).replace(/%[A-F\d]{2}/gi,'x').length>72))throw new Error('新密码至少12个字符，UTF-8编码最多72字节');
 if(b.newPassword&&(Array.from(b.newPassword).length<12||encodeURIComponent(b.newPassword).replace(/%[A-F\d]{2}/gi,'x').length>72))throw new Error('新密码至少12个字符，UTF-8编码最多72字节');
 if(m.key==='users'&&!f.id){b.roleIds=b.roleId?[b.roleId]:[];delete b.roleId;b.legacyRole=b.legacyRole||'STUDENT';}
 if(m.key==='roles'&&!f.id)b.permissionCodes=[];
 if(!await prompt('保存'+m.title,'资料将同步到网页端。'))return;
 let path=m.path+(f.id?'/'+f.id:''),method=f.id?'PATCH':'POST';
 if(f.mode==='password'){path+='/reset-password';method='POST'}
 if(f.mode==='userRoles'){path+='/roles';method='PUT'}
 if(f.mode==='permissions'){path+='/permissions';method='PUT'}
 if(f.mode==='bind'){path+='/items';method='PUT'}
 await this.api(path,b,method);this.setData({catalogEditor:null});await this.reloadCatalog();wx.showToast({title:'已保存'});
 })},
 catalogToggle(e){return this.run(async()=>{const r=this.data.catalogRows.find(r=>r.id===e.currentTarget.dataset.id),m=this.data.catalogModule;if(!await prompt(r.enabled?'停用':'启用',r.label))return;await this.api(m.path+'/'+r.id+'/'+(r.enabled?'disable':'enable'),{version:r.version});await this.reloadCatalog()})}
};
