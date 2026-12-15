"""Only synthetic V2 demo data; all writes use authenticated existing HTTP APIs."""
import json,os,secrets,urllib.request,urllib.error,datetime,subprocess
from pathlib import Path
ROOT=Path(os.environ.get('V2_REPO','D:/dorm-repair/dorm-repair-backend'))
BASE=os.environ.get('V2_DEMO_URL','http://127.0.0.1:18081/api/v2')
assert BASE=='http://127.0.0.1:18081/api/v2','Only isolated local V2 is allowed'
db=subprocess.check_output(['D:/pgsql/bin/psql.exe','-h','127.0.0.1','-U','sota','-w','-d','dorm_repair_v2_dev','-At','-c','select current_database()'],text=True).strip()
assert db=='dorm_repair_v2_dev'
private=ROOT/'work/final-demo-credentials.local.json';credentials=json.loads(private.read_text())
statefile=ROOT/'work/showcase-state.local.json';state=json.loads(statefile.read_text(encoding='utf-8')) if statefile.exists() else {'orders':{},'date':str(datetime.date.today())}
tokens={}
def save():statefile.write_text(json.dumps(state,ensure_ascii=False,indent=2),encoding='utf-8')
def api(name,path,body=None,method=None):
 if name and name not in tokens:
  tokens[name]=api(None,'/auth/login',{'username':name,'password':credentials[name]})['accessToken']
 h={'Content-Type':'application/json'}
 if name:h['Authorization']='Bearer '+tokens[name]
 req=urllib.request.Request(BASE+path,None if body is None else json.dumps(body).encode(),h,method=method or ('POST' if body is not None else 'GET'))
 try:
  with urllib.request.urlopen(req,timeout=45) as r:return json.load(r)
 except urllib.error.HTTPError as e:raise RuntimeError(f'{path}: {e.code} '+e.read().decode()[:400])
SU='synthetic_final_superadmin';AD='synthetic_final_admin'
def allrows(name,path):
 rows=[];page=0
 while True:
  d=api(name,path+(' &'.strip() if '?' in path else '?')+f'page={page}&size=100');rows+=d['items'];page+=1
  if len(rows)>=d['total']:return rows
roles={x['code']:x for x in allrows(SU,'/roles')};users={x['username']:x for x in allrows(SU,'/users')}
def user(name,label,role,legacy):
 if name not in users:
  credentials.setdefault(name,secrets.token_urlsafe(24));private.write_text(json.dumps(credentials,indent=2),encoding='utf-8')
  users[name]=api(SU,'/users',{'username':name,'password':credentials[name],'realName':label,'roleIds':[roles[role]['id']],'legacyRole':legacy})
 return users[name]
surnames=['林','陈','周','许','李','赵','吴','郑','杨','何'];given=['知夏','书宁','子涵','予安','明远','清和']
students=[]
for i in range(60):
 n=f'synthetic_demo_student_{i+1:02}';user(n,surnames[i%10]+given[i//10],'STUDENT','STUDENT');students.append(n)
workers=[]
for i,nm in enumerate(['张建国','李志明','王海涛','陈永强','刘文斌','赵国平','周师傅','吴师傅','郑师傅','何师傅']):
 n=f'synthetic_demo_worker_{i+1:02}';user(n,nm,'REPAIRER','REPAIRER');workers.append(n)
user('synthetic_demo_admin_02','陈老师','FINAL_BUSINESS_ADMIN','ADMIN')
print('Synthetic people ready',flush=True)
rooms=allrows(AD,'/catalog/admin/rooms');rooms=[x for x in rooms if x['kind']=='PRIVATE' and x['enabled']]
res=allrows(AD,'/residencies')
addresses={}
for i,n in enumerate(students):
 room=rooms[i%len(rooms)];uid=users[n]['id']
 if not any(x['userId']==uid and x['roomId']==room['id'] and x['enabled'] for x in res):res.append(api(AD,'/residencies',{'userId':uid,'roomId':room['id'],'validFrom':'2026-01-01T00:00:00+08:00'}))
 a=allrows(n,'/addresses')
 addresses[n]=a[0] if a else api(n,'/addresses',{'roomId':room['id'],'contactName':users[n]['realName'],'phone':'0000000'+str(i).zfill(4)})
items=allrows(AD,'/catalog/admin/items');cats=allrows(AD,'/catalog/admin/categories');catmap={x['id']:x for x in cats}
def root(c):
 while catmap[c].get('parentId'):c=catmap[c]['parentId']
 return c
groups={}
for item in items:groups.setdefault(root(item['categoryId']),[]).append(item)
buildings=allrows(AD,'/catalog/admin/buildings')
zone=datetime.timezone(datetime.timedelta(hours=8));start=datetime.date.today()+datetime.timedelta(days=1)
windows=[]
for day in range(21):
 d=start+datetime.timedelta(days=day)
 for a,b in [(8,12),(14,18)]:windows.append({'startAt':datetime.datetime.combine(d,datetime.time(a),zone).isoformat(),'endAt':datetime.datetime.combine(d,datetime.time(b),zone).isoformat()})
profiles={x['userId']:x for x in allrows(AD,'/workers')};g=list(groups.values())
for i,n in enumerate(workers):
 uid=users[n]['id'];p=profiles.get(uid)
 # Explicit overlapping skills, never all categories for every worker.
 skills=[{'itemId':it['id'],'level':3+(i+j)%3} for j in range(3) for it in g[(i+j)%8]]
 if not p:api(AD,'/workers/'+uid,{'version':0,'baseBuildingId':buildings[i%len(buildings)]['id'],'capacity':6+i%2,'skills':skills,'availability':windows},'PUT')
 elif p['capacity']==4:api(AD,'/workers/'+uid,{'version':p['version'],'baseBuildingId':p['baseBuildingId'],'capacity':6+i%2,'skills':p['skills'],'availability':p['availability']},'PUT')
print('Residency, address, skills and 21-day availability ready',flush=True)
def action(who,oid,path,**body):
 o=api(who,'/orders/'+oid);return api(who,'/orders/'+oid+'/'+path,{'version':o['version'],**body})
def appointment(w,oid,slot):
 d=start+datetime.timedelta(days=slot//8);h=[8,9,10,11,14,15,16,17][slot%8]
 a=datetime.datetime.combine(d,datetime.time(h),zone);return action(w,oid,'appointment',startAt=a.isoformat(),endAt=(a+datetime.timedelta(hours=1)).isoformat())
def execute(index):
 key=f'SYNTHETIC_SHOWCASE_{index:03}';entry=state['orders'].setdefault(key,{})
 if entry.get('stage'):
  # Once provisioned, preserve every later human/browser operation.
  return
 student=students[index%60];worker=workers[index%10];item=g[(index%10)%8][index%len(g[(index%10)%8])]
 # First 60 complete, then selected ongoing scenes distributed across users.
 target='COMPLETED' if index<60 else ['REVIEW','ASSIGN','APPOINTMENT','START','WORK','ACCEPT','EXCEPTION'][index%7]
 if not entry.get('id'):
  # Recover an interrupted conversion by its unique synthetic description.
  # Titles are item names; explicit persisted draft prevents duplicate conversion.
  if not entry.get('draftId'):
   d=api(student,'/drafts',{'itemId':item['id'],'addressId':addresses[student]['id'],'description':key+'：'+item['name']+'，请检查并维修。','timeMode':'ANY'})
   entry['draftId']=d['id'];save()
  d=api(student,'/drafts/'+entry['draftId'])
  if d['state']=='CONVERTED':
   matches=[o for o in allrows(student,'/orders') if o.get('id') and api(student,'/orders/'+o['id']).get('draftId')==entry['draftId']]
   assert len(matches)==1;entry['id']=matches[0]['id']
  else:
   o=api(student,'/drafts/'+entry['draftId']+'/submit',{'version':d['version'],'revisionId':d['revision']['id']});entry['id']=o['id']
  entry.update(student=student,worker=worker,itemId=item['id'],target=target);save()
 oid=entry['id'];o=api(student,'/orders/'+oid)
 if o['stage']=='REVIEW' and target!='REVIEW':action(AD,oid,'review',approved=True,note='演示业务审核')
 o=api(student,'/orders/'+oid)
 if o['stage']=='ASSIGN' and target not in ['REVIEW','ASSIGN']:action(AD,oid,'assign',repairerId=users[worker]['id'],note='按真实技能和可用时间人工确认')
 o=api(student,'/orders/'+oid)
 if o['stage']=='APPOINTMENT' and target not in ['REVIEW','ASSIGN','APPOINTMENT']:appointment(worker,oid,index//10)
 o=api(student,'/orders/'+oid)
 if o['stage']=='START' and target not in ['REVIEW','ASSIGN','APPOINTMENT','START']:action(worker,oid,'start')
 o=api(student,'/orders/'+oid)
 if o['stage']=='WORK':
  if target=='EXCEPTION':action(worker,oid,'exception',type='MISSING_MATERIAL',reason='需补充适配零件，由管理员协调')
  elif target in ['ACCEPT','COMPLETED']:action(worker,oid,'result',description='完成检查与修复，现场功能测试正常。',materials=[{'name':'维修配件','quantity':1}])
 o=api(student,'/orders/'+oid)
 if o['stage']=='ACCEPT' and target=='COMPLETED':action(student,oid,'acceptance',accepted=True)
 o=api(student,'/orders/'+oid)
 if target=='COMPLETED' and index<50 and o.get('evaluation') is None:action(student,oid,'evaluation',stars=3+index%3,comment=['维修及时，沟通清楚。','处理认真，使用正常。','问题解决，感谢师傅。'][index%3])
 entry['stage']=api(student,'/orders/'+oid)['stage'];save()
if __name__=='__main__':
 for i in range(120):
  execute(i)
  if i%10==9:print('Business orders processed',i+1,flush=True)
 print('Completed API-only seed; inspect private state for resumable progress',flush=True)
