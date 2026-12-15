import runpy,json,urllib.request,secrets
from pathlib import Path
s=runpy.run_path(str(Path(__file__).with_name('showcase-seed.py')))
api=s['api'];AD=s['AD'];state=s['state'];save=s['save'];action=s['action'];students=s['students'];workers=s['workers'];allrows=s['allrows']
folder=Path(__file__).resolve().parents[2]/'docs/showcase/fault-images'
sources=json.loads((folder/'sources.json').read_text(encoding='utf-8'))
specs=[('2-05.jpg',2,'门扇玻璃破损','门扇玻璃出现破损，需要检查并更换玻璃。'),('3-08.jpg',3,'室内墙面开裂','门框旁墙面出现裂缝，请检查裂缝并修补。'),('3-09.jpg',3,'踢脚线墙面裂缝','踢脚线附近墙面开裂，请检查修补。'),('4-10.jpg',4,'木窗表面漆层脱落','木窗漆层老化脱落，请修补表面。'),('4-11.jpg',4,'墙面漆层起皮','墙面漆层出现起皮脱落，请处理基层后修补。'),('4-12.jpg',4,'墙面涂层破损','墙面局部涂层破损，需要清理修补。'),('6-15.jpg',6,'窗户玻璃破损','窗户玻璃破裂，请检查并更换。'),('6-16.jpg',6,'公共区域玻璃破损','公共设施玻璃破损，需处理锋利边缘并更换。'),('7-18.jpg',7,'空调滤网积尘','滤网积尘明显，需清洁检查通风效果。'),('7-19.jpg',7,'空调内部滤网清洁','滤网与内部积尘，请检查清理。'),('8-21.jpg',8,'插座烧蚀','插座有烧蚀痕迹，请停用并由维修人员检查更换。')]
existing={x['code']:x for x in allrows(AD,'/catalog/admin/items')};accepted=[]
for i,(filename,root,name,description) in enumerate(specs):
 key='SYNTHETIC_PHOTO_'+str(i+1).zfill(2);entry=state['orders'].setdefault(key,{})
 category=next(x for x in s['cats'] if x.get('parentId')==str(root))
 item=existing.get(key)
 if not item:
  item=api(AD,'/catalog/admin/items',{'code':key,'name':name,'categoryId':category['id'],'estimatedMinutes':30,'isQuick':True});existing[key]=item
 who=students[i]
 if not entry.get('id'):
  if not entry.get('draftId'):
   if not entry.get('imageId'):
    # Token in memory only; original licensed media is uploaded through real image validation.
    api(who,'/auth/me');boundary='----DormDemo'+secrets.token_hex(12)
    body=(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="fault.jpg"\r\nContent-Type: image/jpeg\r\n\r\n').encode()+(folder/filename).read_bytes()+f'\r\n--{boundary}--\r\n'.encode()
    req=urllib.request.Request(s['BASE']+'/images',body,{'Authorization':'Bearer '+s['tokens'][who],'Content-Type':'multipart/form-data; boundary='+boundary})
    entry['imageId']=json.load(urllib.request.urlopen(req))['id'];save()
   draft=api(who,'/drafts',{'itemId':item['id'],'addressId':s['addresses'][who]['id'],'description':description+'（合成演示；附件为授权故障示例，非该宿舍实拍）','imageIds':[entry['imageId']],'timeMode':'ANY'})
   entry['draftId']=draft['id'];save()
  d=api(who,'/drafts/'+entry['draftId'])
  if d['state']=='CONVERTED':
   match=[o for o in allrows(who,'/orders') if api(who,'/orders/'+o['id'])['draftId']==entry['draftId']];assert len(match)==1;entry['id']=match[0]['id']
  else:entry['id']=api(who,'/drafts/'+d['id']+'/submit',{'version':d['version'],'revisionId':d['revision']['id']})['id']
  entry.update(student=who,target='REVIEW',itemId=item['id']);save()
 accepted.append({**next(x for x in sources if x['file']==filename),'orderId':entry['id'],'itemName':name,'description':description})
(folder/'approved-sources.json').write_text(json.dumps(accepted,ensure_ascii=False,indent=2),encoding='utf-8')
print('Licensed illustrated orders',len(accepted),flush=True)
