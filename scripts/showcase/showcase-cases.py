import runpy,json,datetime
from pathlib import Path
s=runpy.run_path(str(Path(__file__).with_name('showcase-seed.py')));api=s['api'];AD=s['AD'];action=s['action'];state=s['state'];save=s['save'];profiles=s['allrows'](AD,'/workers')
# Add the newly maintained photo-specific item skills only to matching specialists.
for idx,n in enumerate(s['workers']):
 p=next(x for x in profiles if x['userId']==s['users'][n]['id']);skills=p['skills'][:];old={x['itemId'] for x in skills};roots={str((idx+j)%8+1) for j in range(3)}
 for item in s['items']:
  if item['code'].startswith('SYNTHETIC_PHOTO_') and s['root'](item['categoryId']) in roots and item['id'] not in old:skills.append({'itemId':item['id'],'level':3+idx%3})
 if skills!=p['skills']:api(AD,'/workers/'+p['userId'],{k:p[k] for k in ['version','baseBuildingId','capacity','availability']}|{'skills':skills},'PUT')
cases=state.setdefault('cases',{})
accepts=[(k,e) for k,e in state['orders'].items() if e.get('target')=='ACCEPT']
for rounds,(key,e) in enumerate(accepts[:2],1):
 marker='rework'+str(rounds)
 if marker in cases:continue
 oid=e['id'];who=e['student'];worker=e['worker'];o=api(who,'/orders/'+oid)
 while o['roundNo']<=rounds:
  if o['stage']=='ACCEPT':action(who,oid,'acceptance',accepted=False,reason='验收时发现同类问题仍存在，请继续检查')
  o=api(who,'/orders/'+oid)
  if o['roundNo']>rounds:break
  if o['stage']=='START':action(worker,oid,'start')
  if api(who,'/orders/'+oid)['stage']=='WORK':action(worker,oid,'result',description='第'+str(o['roundNo'])+'轮复查，更换易损件后测试。',materials=[{'name':'替换配件','quantity':1}])
  o=api(who,'/orders/'+oid)
 cases[marker]={'orderId':oid,'student':who,'worker':worker,'description':str(rounds)+'次返工，停在下一轮待维修'};save()
for i in range(2):
 key='negotiation'+str(i)
 if key in cases:continue
 who=s['students'][20+i];worker=s['workers'][i];prof=next(p for p in profiles if p['userId']==s['users'][worker]['id']);item=prof['skills'][0]['itemId'];day=s['start'];zone=s['zone']
 if key+'Draft' not in cases:
  a=datetime.datetime.combine(day,datetime.time(9),zone);d=api(who,'/drafts',{'itemId':item,'addressId':s['addresses'][who]['id'],'description':'期望时段与师傅可用时间协商示例，请沟通后安排维修。','timeMode':'WINDOW','windowStart':a.isoformat(),'windowEnd':(a+datetime.timedelta(hours=1)).isoformat()});cases[key+'Draft']=d['id'];save()
 d=api(who,'/drafts/'+cases[key+'Draft'])
 if d['state']=='CONVERTED':
  oid=next(o['id'] for o in s['allrows'](who,'/orders') if api(who,'/orders/'+o['id'])['draftId']==d['id'])
 else:oid=api(who,'/drafts/'+d['id']+'/submit',{'version':d['version'],'revisionId':d['revision']['id']})['id']
 if api(who,'/orders/'+oid)['stage']=='REVIEW':action(AD,oid,'review',approved=True)
 if api(who,'/orders/'+oid)['stage']=='ASSIGN':action(AD,oid,'assign',repairerId=prof['userId'])
 if api(worker,'/orders/'+oid)['allowedActions']==['PROPOSE_APPOINTMENT']:
  a=datetime.datetime.combine(day+datetime.timedelta(days=12),datetime.time(14+i),zone);action(worker,oid,'appointment',startAt=a.isoformat(),endAt=(a+datetime.timedelta(hours=1)).isoformat(),reason='原窗口无法安排，提出新时段供学生确认')
 o=api(who,'/orders/'+oid)
 if 'DECIDE_APPOINTMENT' in o['allowedActions']:action(who,oid,'appointment/decision',accepted=False,reason='该时段有课，请再次协商')
 if i==1:
  a=datetime.datetime.combine(day+datetime.timedelta(days=13),datetime.time(14+i),zone);action(worker,oid,'appointment',startAt=a.isoformat(),endAt=(a+datetime.timedelta(hours=1)).isoformat(),reason='根据学生反馈重新提出时段');action(who,oid,'appointment/decision',accepted=True)
 cases[key]={'orderId':oid,'student':who,'worker':worker,'description':'拒绝后等待重新协商' if i==0 else '拒绝后重新协商并确认'};save()
print('Named scenarios ready',len(cases),flush=True)
