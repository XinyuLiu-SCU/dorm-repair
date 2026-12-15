import json,subprocess,urllib.request
from pathlib import Path
root=Path('D:/dorm-repair/dorm-repair-backend');out=Path(__file__).resolve().parents[2]/'work/showcase-results';out.mkdir(exist_ok=True,parents=True)
def sql(q):return subprocess.check_output(['D:/pgsql/bin/psql.exe','-h','127.0.0.1','-U','sota','-w','-d','dorm_repair_v2_dev','-At','-v','ON_ERROR_STOP=1','-c',q],text=True).strip()
checks={
'missing_process':"select count(*) from v2_order v join repair_order o on o.id=v.order_id where o.process_instance_id is null",
'overlapping_active_appointments':"select count(*) from v2_appointment a join v2_appointment b on a.id<b.id and a.repairer_id=b.repairer_id and a.start_at<b.end_at and b.start_at<a.end_at join v2_order x on x.order_id=a.order_id join v2_order y on y.order_id=b.order_id where a.status='CONFIRMED' and b.status='CONFIRMED' and x.stage not in ('COMPLETED','REJECTED') and y.stage not in ('COMPLETED','REJECTED')",
'over_capacity':"select count(*) from v2_worker w where (select count(*) from repair_order o join v2_order v on v.order_id=o.id where o.repairer_id=w.user_id and v.stage not in ('COMPLETED','REJECTED'))>w.capacity",
'skill_mismatch':"select count(*) from v2_order v join repair_order o on o.id=v.order_id join v2_worker w on w.user_id=o.repairer_id where not exists(select 1 from jsonb_array_elements(w.skills) s where s->>'itemId'=v.snapshot->>'itemId')",
'terminal_has_tasks':"select count(*) from v2_order v join repair_order o on o.id=v.order_id join act_ru_task t on t.proc_inst_id_=o.process_instance_id where v.stage in ('COMPLETED','REJECTED')",
'live_missing_task':"select count(*) from v2_order v join repair_order o on o.id=v.order_id where v.stage not in ('COMPLETED','REJECTED') and not exists(select 1 from act_ru_task t where t.proc_inst_id_=o.process_instance_id)",
}
result={k:int(sql(q)) for k,q in checks.items()}
result['counts']=json.loads(sql("select json_build_object('users',(select count(*) from sys_user),'orders',(select count(*) from v2_order),'evaluations',(select count(*) from v2_evaluation),'records',(select count(*) from repair_record),'stages',(select json_agg(x) from (select stage,count(*) from v2_order group by stage order by stage)x))::text"))
(out/'data-consistency.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8');print(json.dumps(result,ensure_ascii=True))
assert all(result[k]==0 for k in checks), 'Consistency issue; inspect before continuing'
