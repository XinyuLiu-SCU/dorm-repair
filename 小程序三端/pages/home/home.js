const BASE=require('../../config').base
Page(Object.assign({
 data:{selectedRole:'student',username:'',password:'',signed:false,busy:false,error:'',facility:null,location:'',view:'scan',report:false,item:0,description:'',items:[],scanInput:'',scanPanel:false,view:'home',orders:[],categories:[],categoryNames:[],cat:0,addresses:[],addressNames:[],addressIndex:0,detail:null,notices:[],drafts:[],photos:[],other:'',visitDate:'',visitStart:'',visitEnd:'',contact:'',phone:''},
 field(e){this.setData({[e.currentTarget.dataset.key]:e.detail.value})},
 request(path,data){return new Promise((resolve,reject)=>wx.request({url:BASE+path,method:data?'POST':'GET',data,header:{'Content-Type':'application/json',...(this.token?{Authorization:'Bearer '+this.token}:{})},success:r=>{if(r.statusCode===401){this.token=null;this.setData({signed:false});reject(new Error(path==='/auth/login'?'账号或密码有误，请核对后重试':'请重新登录'))}else if(r.statusCode>=200&&r.statusCode<300)resolve(r.data);else reject(new Error(path==='/auth/login'&&[400,403].includes(r.statusCode)?'账号或密码有误，请核对后重试':r.statusCode===403?'当前账号无权执行此操作':'请求失败（'+r.statusCode+'）'))},fail:()=>reject(new Error('无法连接本地服务，请确认18081后端已启动，并在开发工具中关闭合法域名校验。'))}))},
 async run(job){if(this.data.busy)return;this.setData({busy:true,error:''});try{await job()}catch(e){this.setData({error:e.message})}finally{this.setData({busy:false})}},
 rolePick(e){this.setData({selectedRole:e.currentTarget.dataset.role,username:'',password:'',error:''})},
 login(){const username=this.data.username.trim();const password=this.data.password;if(!username||!password){this.setData({error:!username?'请输入账号':'请输入密码'});return}this.run(async()=>{const r=await this.request('/auth/login',{username,password});this.token=r.accessToken;const u=await this.request('/auth/me');const permissions=u.permissions||[];const role=permissions.includes('legacy:admin')?'admin':permissions.includes('legacy:repairer')?'worker':permissions.includes('draft:own')?'student':'';
 if(!role)throw new Error('当前账号没有业务工作区权限');
 getApp().globalData={token:this.token,user:u,role};
 if(role!=='student'){await new Promise((ok,no)=>wx.redirectTo({url:'/pages/'+role+'/home',success:ok,fail:no}));return}
 this.setData({role:'student',signed:true,password:'',name:u.realName,contact:u.realName,phone:u.phone||''});await this.loadHome()})},

 async resolve(value){const match=String(value).match(/(?:scan=|\/)([a-f0-9]{64})(?:$|[&#?])/);const token=match?match[1]:String(value).trim();if(!/^[a-f0-9]{64}$/.test(token))throw new Error('这不是有效的设施报修二维码');const f=await this.request('/facilities/resolve/'+token);const loc=f.location||{};this.setData({facility:f,location:[loc.campusName,loc.buildingName,loc.floorName,loc.roomNo,f.publicZone].filter(Boolean).join(' / '),items:(f.items||[]).map(i=>i.name).concat(['其他']),view:'scan',report:false,item:0,scanPanel:false,description:'',photos:[],uploadedPhotos:{},savedImageIds:[],savedReport:null})},
 scan(){wx.scanCode({onlyFromCamera:true,scanType:['qrCode'],success:r=>this.run(()=>this.resolve(r.result)),fail:e=>{if(!/cancel/i.test(e.errMsg||''))this.setData({error:'摄像头扫码未完成。在电脑模拟器中请使用“选择二维码图片”。'})}})},
 selectQR(){wx.chooseMedia({count:1,mediaType:['image'],sourceType:['album'],success:r=>this.run(async()=>{
 const path=r.tempFiles[0].tempFilePath;
 const info=await new Promise((ok,no)=>wx.getImageInfo({src:path,success:ok,fail:no}));
 const scale=Math.min(1,1400/Math.max(info.width,info.height));
 const width=Math.round(info.width*scale),height=Math.round(info.height*scale);
 const canvas=wx.createOffscreenCanvas({type:'2d',width,height});
 const img=canvas.createImage();
 await new Promise((ok,no)=>{img.onload=ok;img.onerror=()=>no(new Error('图片无法读取'));img.src=path});
 const ctx=canvas.getContext('2d');ctx.fillStyle='#fff';ctx.fillRect(0,0,width,height);ctx.drawImage(img,0,0,width,height);
 let content;try{content=require('../../vendor/qrdecode')(ctx.getImageData(0,0,width,height).data,width,height)}catch(e){throw new Error('没有识别到二维码，请选择二维码包中的清晰图片。')}
 await this.resolve(content);
 }),fail:e=>{if(!/cancel/i.test(e.errMsg||''))this.setData({error:'选择图片失败，请重试。'})}})},

 toggle(){this.setData({scanPanel:!this.data.scanPanel,scanInput:''})},
 resolveInput(){this.run(()=>this.resolve(this.data.scanInput))},
 report(){this.setData({report:true,view:'report',reportReturnView:'scan'})},
 choose(e){this.setData({item:Number(e.detail.value)})},

 stage(code){return ({REVIEW:'待审核',ASSIGN:'待派单',APPOINTMENT:'时段待协调',START:'待开始维修',WORK:'维修中',EXCEPTION:'异常待协调',ACCEPT:'待验收',COMPLETED:'已完成',REJECTED:'已驳回'})[code]||code},
 time(v){if(!v)return '—';const d=new Date(v);return d.getFullYear()+'/'+String(d.getMonth()+1).padStart(2,'0')+'/'+String(d.getDate()).padStart(2,'0')+' '+String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0')},
 loc(f){const l=f.location||f;return [l.campusName,l.buildingName,l.floorName,l.roomNo,f.publicZone,f.locationText].filter(Boolean).join(' / ')},
 async loadHome(){const [o,c,a]=await Promise.all([this.request('/orders?size=100'),this.request('/catalog/tree'),this.request('/addresses?size=100')]);this.setData({orders:o.items.map(r=>({...r,stageLabel:this.stage(r.stage),timeLabel:this.time(r.createdAt)})),categories:c,categoryNames:c.map(r=>r.name),addresses:a.items.filter(a=>a.enabled),addressNames:a.items.filter(a=>a.enabled).map(r=>this.loc(r)||r.contactName||'已保存地址')})},
 navigate(e){const view=e.currentTarget.dataset.view;this.run(async()=>{this.setData({view,detail:null});if(view==='account')await this.loadAccount();if(view==='home'||view==='orders')await this.loadHome();if(view==='messages'){const n=await this.request('/messages?kind=notice');const m=await this.request('/messages?kind=event');this.setData({notices:n.items.concat(m.items).map(r=>({...r,messageKey:r.kind+':'+r.id,timeLabel:this.time(r.sentAt)})).sort((a,b)=>Date.parse(b.sentAt)-Date.parse(a.sentAt))})}if(view==='drafts'){const d=await this.request('/drafts?size=100');this.setData({drafts:d.items.map(r=>({...r,timeLabel:this.time(r.createdAt)}))})}})},
 openOrder(e){const id=e.currentTarget.dataset.id;this.run(async()=>{const [d,h]=await Promise.all([this.request('/orders/'+id),this.request('/orders/'+id+'/events?size=100')]);const a=d.appointments&&d.appointments[0];this.setData({view:'detail',detail:{...d,timeLabel:this.time(d.createdAt),stageLabel:this.stage(d.stage),location:this.loc(d.snapshot.addressSnapshot||{}),visit:a?this.time(a.startAt)+' 至 '+this.time(a.endAt):'尚未安排',history:h.items.map(r=>({...r,timeLabel:this.time(r.createdAt),label:({SUBMITTED:'提交报修',REVIEWED:'管理员审核',ASSIGNED:'分配维修人员',REPAIR_STARTED:'开始维修',RESULT_SUBMITTED:'提交维修结果',ACCEPTED:'验收通过',EXCEPTION_REPORTED:'报告维修异常',EXCEPTION_HANDLED:'处理维修异常',MATERIAL_SUPPLEMENTED:'补充配件信息',APPOINTMENT_PROPOSED:'提出上门安排',APPOINTMENT_NOTIFIED:'通知改期',EVALUATED:'维修评价'})[r.action]||'工单处理记录'}))}})})},
 async loadItems(index){const c=this.data.categories[index];const items=await this.request('/catalog/select/items?parentId='+c.id);this.setData({cat:index,itemRecords:items,items:items.map(r=>r.name).concat(['其他']),item:0})},
 leaveReport(){
  if(this.data.busy || this.data.view!=='report')return
  wx.showModal({
   title:'返回上一页？',
   content:'这次未保存的填写内容将丢失。',
   confirmText:'返回',
   cancelText:'继续填写',
   success:({confirm})=>{
    if(confirm && !this.data.busy && this.data.view==='report'){
     this.setData({view:this.data.reportReturnView||'home',report:false,error:''})
     wx.pageScrollTo({scrollTop:0,duration:0})
    }
   }
  })
 },
 normalReport(){this.run(async()=>{this.setData({view:'report',reportReturnView:'home',facility:null,report:true,description:'',photos:[],savedReport:null,savedImageIds:[],uploadedPhotos:{}});await this.loadItems(0)})},
 category(e){this.run(()=>this.loadItems(Number(e.detail.value)))},
 address(e){this.setData({addressIndex:Number(e.detail.value)})},
 visitField(e){this.setData({[e.currentTarget.dataset.key]:e.detail.value})},
 photo(){wx.chooseMedia({count:3,mediaType:['image'],success:r=>this.setData({photos:r.tempFiles.map(f=>f.tempFilePath)})})},
 logout(){getApp().globalData={};this.token=null;wx.reLaunch({url:'/pages/home/home'})}
},require('../../business')))
