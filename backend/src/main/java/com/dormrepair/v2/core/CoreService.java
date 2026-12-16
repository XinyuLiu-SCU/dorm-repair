package com.dormrepair.v2.core;
import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.fasterxml.jackson.databind.*;
import com.dormrepair.v2.identity.*;
import com.dormrepair.v2.preparation.PreparationService;
import com.dormrepair.v2.platform.api.*;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.flowable.engine.ProcessEngine;
import org.flowable.task.api.Task;
/** JDBC and real Flowable commands participate in the same Spring transaction. */
@Service @ConditionalOnProperty(name="app.v2.core.enabled",havingValue="true")
public class CoreService {
 final JdbcTemplate db;final RbacIdentity security;final SecurityAudit audit;final ObjectMapper json;final PreparationService preparation;final ProcessEngine engine;
 public CoreService(JdbcTemplate d,RbacIdentity s,SecurityAudit a,ObjectMapper j,PreparationService p,ProcessEngine e){db=d;security=s;audit=a;json=j;preparation=p;engine=e;}
 static ResponseStatusException fail(int s){return new ResponseStatusException(HttpStatus.valueOf(s));}
 long id(Object value){if(!(value instanceof String s))throw fail(400);return V2Id.parse(s).value();}
 String text(Object value,int max){if(!(value instanceof String s)||s.isBlank()||s.length()>max)throw fail(400);return s.trim();}
 String optional(Map<String,Object>b,String key,int max){return b.containsKey(key)?text(b.get(key),max):"";}
 boolean bool(Object x){if(!(x instanceof Boolean b))throw fail(400);return b;}
 int integer(Object x,int min,int max){if(!(x instanceof Integer n)||n<min||n>max)throw fail(400);return n;}
 void keys(Map<String,Object>b,String... keys){if(!Set.of(keys).containsAll(b.keySet()))throw fail(400);}
 String encode(Object x){try{return json.writeValueAsString(x);}catch(Exception e){throw new IllegalStateException(e);}}
 JsonNode tree(Object x){try{return json.readTree(x.toString());}catch(Exception e){throw new IllegalStateException(e);}}
 OffsetDateTime time(Object x){try{return x instanceof java.sql.Timestamp t?t.toInstant().atOffset(ZoneOffset.UTC):x instanceof OffsetDateTime d?d:OffsetDateTime.parse((String)x);}catch(Exception e){throw fail(400);}}
 void lock(){db.queryForObject("select guard_key from public.system_guard where guard_key='rbac-admin' for update",String.class);}
 void version(Map<String,Object>row,Map<String,Object>b){if(integer(b.get("version"),0,Integer.MAX_VALUE)!=((Number)row.get("version")).intValue())throw fail(409);}
 RbacIdentity.Identity actor(){return security.actor();}
 boolean admin(RbacIdentity.Identity a){return a.permissions().contains("legacy:admin");}
 boolean owner(Map<String,Object>o,RbacIdentity.Identity a){return a.permissions().contains("draft:own")&&Objects.equals(((Number)o.get("student_id")).longValue(),a.user().id());}
 boolean worker(Map<String,Object>o,RbacIdentity.Identity a){return a.permissions().contains("legacy:repairer")&&o.get("repairer_id")!=null&&Objects.equals(((Number)o.get("repairer_id")).longValue(),a.user().id());}
 static final String ORDER="select o.*,v.draft_id,v.revision_id,v.snapshot,v.version,v.stage,v.round_no,v.process_definition_id from public.repair_order o join public.v2_order v on v.order_id=o.id";
 Map<String,Object> order(long id,boolean write){var rows=db.queryForList(ORDER+" where o.id=?"+(write?" for update of o,v":""),id);if(rows.isEmpty())throw fail(404);var o=rows.getFirst();var a=actor();if(!admin(a)&&!owner(o,a)&&!worker(o,a))throw fail(404);return o;}
 Map<String,Object> view(Map<String,Object>row){var out=new LinkedHashMap<String,Object>();row.forEach((k,v)->{String[] p=k.split("_");String key=p[0];for(int i=1;i<p.length;i++)key+=Character.toUpperCase(p[i].charAt(0))+p[i].substring(1);Object val=v;if(v!=null&&(k.equals("id")||k.endsWith("_id")))val=v.toString();else if(v!=null&&v.getClass().getName().equals("org.postgresql.util.PGobject"))val=tree(v);else if(v instanceof java.sql.Timestamp t)val=t.toInstant().toString();out.put(key,val);});return out;}
 List<Task> tasks(Map<String,Object>o){return engine.getTaskService().createTaskQuery().processInstanceId(o.get("process_instance_id").toString()).list();}
 Task task(Map<String,Object>o,String key){var ts=tasks(o);if(ts.size()!=1||!key.equals(ts.getFirst().getTaskDefinitionKey()))throw fail(409);var p=engine.getRuntimeService().createProcessInstanceQuery().processInstanceId(o.get("process_instance_id").toString()).singleResult();if(p==null||!("repair-order:"+o.get("id")).equals(p.getBusinessKey())||p.isSuspended())throw fail(409);return ts.getFirst();}
 String node(Map<String,Object>o){var ts=tasks(o);if(ts.isEmpty())return "";if(ts.size()!=1)throw fail(409);return ts.getFirst().getTaskDefinitionKey();}
 List<String> actions(Map<String,Object>o){var a=actor();String n=node(o);var r=new ArrayList<String>();if(admin(a)){if(n.equals("review"))r.add("REVIEW");if(n.equals("assign"))r.add("ASSIGN");if(n.equals("exceptionHandle"))r.add("HANDLE_EXCEPTION");if(n.equals("appointmentStudent")&&pendingAppointment(o.get("id")))r.add("REMIND_APPOINTMENT");}if(worker(o,a)){if(n.equals("appointmentRepairer"))r.add("PROPOSE_APPOINTMENT");if(n.equals("startRepair")){r.add("START_REPAIR");r.add("PROPOSE_APPOINTMENT");}if(n.equals("repairWork")){r.add("SUBMIT_RESULT");r.add("REPORT_EXCEPTION");}}if(owner(o,a)){if(n.equals("appointmentStudent")&&pendingAppointment(o.get("id")))r.add("DECIDE_APPOINTMENT");if(n.equals("startRepair")&&notifiedAppointment(o.get("id")))r.add("DECLINE_NOTIFIED_APPOINTMENT");if(n.equals("studentAccept"))r.add("ACCEPT");if("COMPLETED".equals(o.get("status"))&&db.queryForObject("select count(*) from public.v2_evaluation where order_id=?",Integer.class,o.get("id"))==0)r.add("EVALUATE");}return r;}
 void require(Map<String,Object>o,String action){var a=actor();boolean capability=switch(action){case "REVIEW","ASSIGN","HANDLE_EXCEPTION","REMIND_APPOINTMENT"->admin(a);case "PROPOSE_APPOINTMENT","START_REPAIR","SUBMIT_RESULT","REPORT_EXCEPTION"->worker(o,a);default->owner(o,a);};if(!capability)throw fail(403);if(!actions(o).contains(action))throw fail(409);}
 void complete(Map<String,Object>o,String node,Map<String,Object>vars,String terminal){var t=task(o,node);engine.getTaskService().complete(t.getId(),vars);String n=node(o);String stage=switch(n){case "review"->"REVIEW";case "assign"->"ASSIGN";case "appointmentRepairer","appointmentStudent"->"APPOINTMENT";case "startRepair"->"START";case "repairWork"->"WORK";case "exceptionHandle"->"EXCEPTION";case "studentAccept"->"ACCEPT";case ""->terminal;default->throw fail(409);};if(stage==null)throw fail(409);String status=switch(stage){case "REVIEW"->"PENDING";case "ASSIGN"->"APPROVED";case "APPOINTMENT","START"->((Number)o.get("round_no")).intValue()>1?"REWORK":"ASSIGNED";case "WORK","EXCEPTION"->"IN_PROGRESS";case "ACCEPT"->"WAITING_ACCEPTANCE";case "COMPLETED","REJECTED"->stage;default->throw fail(409);};if(db.update("update public.v2_order set stage=?,version=version+1,round_no=? where order_id=? and version=?",stage,o.get("round_no"),o.get("id"),o.get("version"))!=1)throw fail(409);db.update("update public.repair_order set status=?,updated_at=current_timestamp where id=?",status,o.get("id"));}
 void event(Map<String,Object>o,String action,String note,Object data){long who=actor().user().id();db.update("insert into public.v2_order_event(order_id,actor_id,action,note,details) values (?,?,?,?,?::jsonb)",o.get("id"),who,action,note,encode(data));audit.record(who,"CORE_"+action,"REPAIR_ORDER",((Number)o.get("id")).longValue(),Map.of());}
 @Transactional public Object submit(long draft,Map<String,Object>b){keys(b,"version","revisionId");lock();long who=security.require("draft:own").user().id();var ds=db.queryForList("select * from public.repair_draft where id=? and owner_id=? for update",draft,who);if(ds.isEmpty())throw fail(404);var d=ds.getFirst();version(d,b);long revision=id(b.get("revisionId"));var snapshot=preparation.validateSubmission(draft,revision,who);String title=tree(encode(snapshot.get("itemSnapshot"))).path("name").asText("宿舍报修");if(title.length()>100)title=title.substring(0,100);long order=db.queryForObject("insert into public.repair_order(student_id,title,description,location,status) values (?,?,?,?, 'PENDING') returning id",Long.class,who,title,snapshot.get("description"),"V2 地址快照见详情");var process=engine.getRuntimeService().startProcessInstanceByKey("dormRepairV2","repair-order:"+order,Map.of("studentId",Long.toString(who),"orderId",order));db.update("update public.repair_order set process_instance_id=? where id=?",process.getId(),order);db.update("insert into public.v2_order(order_id,draft_id,revision_id,snapshot,process_definition_id) values (?,?,?,?::jsonb,?)",order,draft,revision,encode(snapshot),process.getProcessDefinitionId());db.update("update public.repair_draft set state='CONVERTED',version=version+1 where id=?",draft);var o=order(order,false);task(o,"review");event(o,"SUBMITTED","",Map.of("revisionId",Long.toString(revision)));return detail(order);}
 @Transactional(readOnly=true) public Object detail(long id){var o=order(id,false);var v=view(o);v.put("studentName",personName(o.get("student_id")));v.put("repairerName",personName(o.get("repairer_id")));v.put("allowedActions",actions(o));
 if(worker(o,actor())&&"WORK".equals(o.get("stage"))){
  var requested=db.queryForList("select details->'material' as material from public.v2_order_event where order_id=? and action in ('EXCEPTION_REPORTED','MATERIAL_SUPPLEMENTED') and details->'material' is not null and id>coalesce((select max(id) from public.v2_order_event where order_id=? and action='RESULT_SUBMITTED'),0) order by id desc limit 20",id,id);
  v.put("requestedMaterials",requested.stream().map(r->tree(r.get("material"))).toList());
 }
 if("EXCEPTION".equals(o.get("stage"))){
  db.queryForList("select note, details->>'type' as type from public.v2_order_event where order_id=? and action in ('EXCEPTION_REPORTED','MATERIAL_SUPPLEMENTED') order by id desc limit 1",id)
    .stream().findFirst().ifPresent(report->v.put("exceptionReport",view(report)));
 }v.putAll(view(db.queryForMap("""
   select max(created_at) filter(where action='REPAIR_STARTED' and details->>'round'=?) as started_at,
          max(created_at) filter(where action='RESULT_SUBMITTED' and details->>'round'=?) as finished_at,
          max(created_at) filter(where action='ACCEPTED') as accepted_at
   from public.v2_order_event where order_id=?
   """,o.get("round_no").toString(),o.get("round_no").toString(),id)));
 v.put("recordsTotal",db.queryForObject("select count(*) from public.repair_record where order_id=?",Long.class,id));v.put("appointmentsTotal",db.queryForObject("select count(*) from public.v2_appointment where order_id=?",Long.class,id));v.put("appointments",db.queryForList(APPOINTMENT_HISTORY+" where a.order_id=? order by a.id desc limit 100",id).stream().map(this::view).toList());v.put("records",db.queryForList("select * from public.repair_record where order_id=? order by id limit 100",id).stream().map(this::view).toList());v.put("evaluation",db.queryForList("select * from public.v2_evaluation where order_id=?",id).stream().map(this::view).findFirst().orElse(null));return v;}
 String scope(RbacIdentity.Identity a){if(admin(a))return "true";var parts=new ArrayList<String>();if(a.permissions().contains("draft:own"))parts.add("o.student_id="+a.user().id());if(a.permissions().contains("legacy:repairer"))parts.add("o.repairer_id="+a.user().id());return parts.isEmpty()?"false":"("+String.join(" or ",parts)+")";}
 @Transactional(readOnly=true) public Object list(int page,int size,String stage,LocalDate from,LocalDate to,boolean oldest){var req=new V2Page.Request(page,size);String filter=scope(actor());var args=new ArrayList<Object>();if(stage!=null){if(!Set.of("REVIEW","ASSIGN","APPOINTMENT","START","WORK","EXCEPTION","ACCEPT","COMPLETED","REJECTED").contains(stage))throw fail(400);filter+=" and v.stage=?";args.add(stage);}filter+=dateFilter(from,to,args);long count=db.queryForObject("select count(*) from public.repair_order o join public.v2_order v on v.order_id=o.id where "+filter,Long.class,args.toArray());args.add(size);args.add(req.offset());return new V2Page<>(db.queryForList("select o.id,o.title,o.status,o.student_id,o.repairer_id,o.created_at,v.stage,v.version,"+TIME_COLUMNS+",v.round_no,case when v.stage='EXCEPTION' then (select case when e.details->>'type'='UNABLE_ENTRY' then '无法入室：'||e.note when e.details->>'type'='MISSING_MATERIAL' then '缺件：'||e.note else e.note end from public.v2_order_event e where e.order_id=o.id and e.action in ('EXCEPTION_REPORTED','MATERIAL_SUPPLEMENTED') order by e.id desc limit 1) end as exception_note,(v.snapshot #>> '{itemSnapshot,needsClassification}') is not distinct from 'true' as needs_classification from public.repair_order o join public.v2_order v on v.order_id=o.id where "+filter+" order by "+timeSort(oldest)+" limit ? offset ?",args.toArray()).stream().map(this::view).toList(),page,size,count);}
 @Transactional public Object review(long id,Map<String,Object>b){keys(b,"version","approved","note","itemId");lock();var o=order(id,true);version(o,b);require(o,"REVIEW");boolean yes=bool(b.get("approved"));String note=optional(b,"note",1000);var snapshot=tree(o.get("snapshot"));
 if(yes&&snapshot.path("itemSnapshot").path("needsClassification").asBoolean()){
  long itemId=id(b.get("itemId"));
  var items=db.queryForList("with recursive valid as (select id from public.repair_category where parent_id is null and enabled union all select c.id from public.repair_category c join valid p on c.parent_id=p.id where c.enabled) select i.*,c.name as category_name from public.repair_item i join valid v on v.id=i.category_id join public.repair_category c on c.id=i.category_id where i.id=? and i.enabled",itemId);
  if(items.isEmpty())throw fail(400);var item=items.getFirst();
  if(snapshot.hasNonNull("facilityId")&&db.queryForObject("select count(*) from public.facility f join public.facility_type_repair_item t on t.type_id=f.facility_type_id where f.id=? and t.item_id=?",Integer.class,id(snapshot.path("facilityId").asText()),itemId)!=1)throw fail(400);
  var updated=(com.fasterxml.jackson.databind.node.ObjectNode)snapshot;
  if(snapshot.hasNonNull("categorySnapshot"))updated.set("reportedCategory",snapshot.get("categorySnapshot"));
  if(snapshot.path("itemSnapshot").hasNonNull("customItemName"))updated.put("reportedItemName",snapshot.path("itemSnapshot").path("customItemName").asText());
  updated.put("itemId",Long.toString(itemId));updated.put("categoryId",item.get("category_id").toString());updated.put("estimatedMinutes",((Number)item.get("estimated_minutes")).intValue());
  updated.set("itemSnapshot",tree(encode(view(item))));updated.set("categorySnapshot",tree(encode(Map.of("id",item.get("category_id").toString(),"name",item.get("category_name")))));
  db.update("update public.v2_order set snapshot=?::jsonb where order_id=?",updated.toString(),id);db.update("update public.repair_order set title=? where id=?",item.get("name"),id);event(o,"CLASSIFIED","",Map.of("itemId",Long.toString(itemId)));
 }
 complete(o,"review",Map.of("reviewApproved",yes),"REJECTED");event(o,"REVIEWED",note,Map.of("approved",yes));return detail(id);}
 Map<String,Object> workerProfile(long user){var rows=db.queryForList("select w.*,u.real_name from public.v2_worker w join public.sys_user u on u.id=w.user_id where w.user_id=? and u.enabled",user);if(rows.isEmpty()||!new RbacRepository(db).permissions(user).contains("legacy:repairer"))throw fail(409);return rows.getFirst();}
 int load(long user){return db.queryForObject("select count(*) from public.repair_order o join public.v2_order v on v.order_id=o.id where o.repairer_id=? and o.status not in ('COMPLETED','REJECTED')",Integer.class,user);}
 int skill(Map<String,Object>w,String item){for(var s:tree(w.get("skills")))if(item.equals(s.path("itemId").asText()))return s.path("level").asInt();return 0;}
 boolean slot(long user,long order,OffsetDateTime start,OffsetDateTime end){if(!start.isBefore(end)||!start.isAfter(OffsetDateTime.now()))return false;var w=workerProfile(user);boolean fits=false;for(var a:tree(w.get("availability")))if(!start.isBefore(time(a.path("startAt").asText()))&&!end.isAfter(time(a.path("endAt").asText())))fits=true;return fits&&db.queryForObject("select count(*) from public.v2_appointment a join public.repair_order o on o.id=a.order_id where a.repairer_id=? and a.order_id<>? and (a.status='CONFIRMED' or (a.status='PROPOSED' and a.confirm_by>current_timestamp)) and o.status not in ('COMPLETED','REJECTED') and a.start_at<? and a.end_at>?",Integer.class,user,order,end,start)==0;}
 OffsetDateTime[] available(Map<String,Object>w,JsonNode snap,long order,boolean preferred){int minutes=snap.path("estimatedMinutes").asInt(30);OffsetDateTime earliest=OffsetDateTime.now().plusMinutes(1),last=earliest.plusDays(90);if(preferred&&"WINDOW".equals(snap.path("timeMode").asText())){earliest=time(snap.path("windowStart").asText());last=time(snap.path("windowEnd").asText());}long user=((Number)w.get("user_id")).longValue();for(var win:tree(w.get("availability"))){var start=time(win.path("startAt").asText());if(start.isBefore(earliest))start=earliest;var end=time(win.path("endAt").asText());if(end.isAfter(last))end=last;for(int attempt=0;attempt<100&&!start.plusMinutes(minutes).isAfter(end);attempt++){if(slot(user,order,start,start.plusMinutes(minutes)))return new OffsetDateTime[]{start,start.plusMinutes(minutes)};Object until=db.queryForObject("select max(a.end_at) from public.v2_appointment a join public.repair_order o on o.id=a.order_id where a.repairer_id=? and a.order_id<>? and (a.status='CONFIRMED' or (a.status='PROPOSED' and a.confirm_by>current_timestamp)) and o.status not in ('COMPLETED','REJECTED') and a.start_at<? and a.end_at>?",Object.class,user,order,start.plusMinutes(minutes),start);if(until==null)break;start=time(until);}}return null;}
 @Transactional public Object assign(long id,Map<String,Object>b){keys(b,"version","repairerId","note");lock();var o=order(id,true);version(o,b);require(o,"ASSIGN");long user=id(b.get("repairerId"));var w=workerProfile(user);var snap=tree(o.get("snapshot"));if(skill(w,snap.path("itemId").asText())<1||load(user)>=((Number)w.get("capacity")).intValue()||available(w,snap,id,false)==null)throw fail(409);db.update("update public.repair_order set repairer_id=? where id=?",user,id);complete(o,"assign",Map.of("repairerId",Long.toString(user)),null);event(o,"ASSIGNED",optional(b,"note",1000),Map.of("repairerId",Long.toString(user)));if("WINDOW".equals(snap.path("timeMode").asText())){var planned=available(w,snap,id,true);if(planned!=null){var assigned=order(id,true);db.update("insert into public.v2_appointment(order_id,repairer_id,start_at,end_at,status,proposer_id,decided_by,reason) values (?,?,?,?,'CONFIRMED',?,?,?)",id,user,planned[0],planned[1],actor().user().id(),actor().user().id(),"按学生指定时段自动安排");complete(assigned,"appointmentRepairer",Map.of("appointmentReady",true),null);event(assigned,"APPOINTMENT_AUTO_SCHEDULED","按学生指定时段自动安排",Map.of("requiresStudentConfirmation",false));}}return detail(id);}
 static final String APPOINTMENT_HISTORY="""
   select a.*, proposer.real_name as proposer_name, decider.real_name as decider_name, previous.start_at as previous_start_at, previous.end_at as previous_end_at
   from public.v2_appointment a
   join public.sys_user proposer on proposer.id=a.proposer_id
   left join public.sys_user decider on decider.id=a.decided_by
   left join public.v2_appointment previous on previous.id=a.supersedes_id
   """;
 String personName(Object id){
  return id==null?null:db.queryForObject("select real_name from public.sys_user where id=?",String.class,id);
 }
 boolean pendingAppointment(Object id){
  return db.queryForObject("select exists(select 1 from public.v2_appointment where order_id=? and status='PROPOSED' and confirm_by>current_timestamp)",Boolean.class,id);
 }
 boolean notifiedAppointment(Object id){
  return db.queryForObject("select exists(select 1 from public.v2_appointment where order_id=? and status='CONFIRMED' and notification_only and end_at>current_timestamp)",Boolean.class,id);
 }
 boolean publicLocation(JsonNode snapshot){
  var address=snapshot.path("addressSnapshot");
  var facility=snapshot.path("facilitySnapshot");
  return "PUBLIC".equals(address.path("location").path("kind").asText())
    || (facility.hasNonNull("id")&&!facility.hasNonNull("roomId")&&!facility.path("publicZone").asText("").isBlank());
 }
 void reopenAppointment(Map<String,Object> order){
  engine.getRuntimeService().createChangeActivityStateBuilder()
    .processInstanceId(order.get("process_instance_id").toString())
    .moveActivityIdTo("startRepair","appointmentRepairer").changeState();
 }
 @Transactional public Object appointment(long id,Map<String,Object>b){
  keys(b,"version","startAt","endAt","reason","needsStudentPresence");
  lock();var order=order(id,true);version(order,b);require(order,"PROPOSE_APPOINTMENT");
  boolean reschedule=node(order).equals("startRepair");
  var start=time(b.get("startAt"));var end=time(b.get("endAt"));var snapshot=tree(order.get("snapshot"));
  long worker=((Number)order.get("repairer_id")).longValue();
  if(Duration.between(start,end).toMinutes()<snapshot.path("estimatedMinutes").asInt(30)||!slot(worker,id,start,end))throw fail(409);
  boolean insideWindow=!"WINDOW".equals(snapshot.path("timeMode").asText())
    || (!start.isBefore(time(snapshot.path("windowStart").asText()))&&!end.isAfter(time(snapshot.path("windowEnd").asText())));
  boolean needsPresence=b.containsKey("needsStudentPresence")&&bool(b.get("needsStudentPresence"));
  boolean publicArea=publicLocation(snapshot);
  boolean wasScheduled=db.queryForObject("select exists(select 1 from public.v2_appointment where order_id=?)",Boolean.class,id);
  boolean needsConfirmation=needsPresence||(!publicArea&&(reschedule||!insideWindow||wasScheduled));
  String reason=reschedule?text(b.get("reason"),500):optional(b,"reason",500);
  var previous=db.queryForList("select id from public.v2_appointment where order_id=? and status='CONFIRMED'",id);
  Long supersedes=previous.isEmpty()?null:((Number)previous.getFirst().get("id")).longValue();
  boolean notificationOnly=!needsConfirmation&&(reschedule||!insideWindow);
  OffsetDateTime latest=OffsetDateTime.now().plusHours(24);
  OffsetDateTime confirmBy=needsConfirmation?(start.isBefore(latest)?start:latest):null;
  if(reschedule)reopenAppointment(order);
  db.update("update public.v2_appointment set status='CANCELED' where order_id=? and status in ('PROPOSED','CONFIRMED')",id);
  db.update("""
    insert into public.v2_appointment(order_id,repairer_id,start_at,end_at,status,proposer_id,reason,
      confirm_by,notification_only,supersedes_id) values (?,?,?,?,?,?,?,?,?,?)
    """,id,worker,start,end,needsConfirmation?"PROPOSED":"CONFIRMED",worker,reason,confirmBy,notificationOnly,supersedes);
  complete(order,"appointmentRepairer",Map.of("appointmentReady",!needsConfirmation),null);
  event(order,notificationOnly?"APPOINTMENT_NOTIFIED":"APPOINTMENT_PROPOSED",reason,Map.of("requiresStudentConfirmation",needsConfirmation));
  return detail(id);
 }
 @Transactional public Object decideAppointment(long id,Map<String,Object>b){
  keys(b,"version","accepted","reason");lock();var order=order(id,true);version(order,b);
  boolean accepted=bool(b.get("accepted"));boolean notified=node(order).equals("startRepair");
  require(order,notified?"DECLINE_NOTIFIED_APPOINTMENT":"DECIDE_APPOINTMENT");
  if(notified&&accepted)throw fail(409);
  var active=db.queryForMap("select * from public.v2_appointment where order_id=? and status=?",id,notified?"CONFIRMED":"PROPOSED");
  if(accepted&&!slot(((Number)active.get("repairer_id")).longValue(),id,time(active.get("start_at")),time(active.get("end_at"))))throw fail(409);
  String reason=optional(b,"reason",500);
  int changed=db.update("""
    update public.v2_appointment set status=?,decided_by=?,decided_at=clock_timestamp(),decision_reason=?
    where id=? and (status='CONFIRMED' or confirm_by>clock_timestamp())
    """,accepted?"CONFIRMED":"DECLINED",actor().user().id(),reason,active.get("id"));
  if(changed!=1)throw fail(409);
  if(notified){
   reopenAppointment(order);
   if(db.update("update public.v2_order set stage='APPOINTMENT',version=version+1 where order_id=? and version=?",id,order.get("version"))!=1)throw fail(409);
  }else complete(order,"appointmentStudent",Map.of("adjustmentAccepted",accepted),null);
  event(order,"APPOINTMENT_DECIDED",reason,Map.of("accepted",accepted));
  return detail(id);
 }
 @Transactional public Object remindAppointment(long id,Map<String,Object>b){
  keys(b,"version");lock();var order=order(id,true);version(order,b);require(order,"REMIND_APPOINTMENT");
  int changed=db.update("""
    update public.v2_appointment set reminded_at=clock_timestamp()
    where order_id=? and status='PROPOSED' and confirm_by>clock_timestamp() and reminded_at is null
    """,id);
  if(changed!=1)throw fail(409);
  event(order,"APPOINTMENT_REMINDER","请确认师傅提出的上门时间",Map.of());
  return detail(id);
 }
 @Transactional public void expireAppointments(){
  lock();
  var overdue=db.queryForList("""
    select a.id as appointment_id,o.*,v.version,v.round_no
    from public.v2_appointment a join public.repair_order o on o.id=a.order_id
    join public.v2_order v on v.order_id=o.id
    where a.status='PROPOSED' and a.confirm_by<=clock_timestamp() and v.stage='APPOINTMENT'
    order by a.confirm_by limit 100
    """);
  for(var order:overdue){
   if(!node(order).equals("appointmentStudent"))continue;
   db.update("update public.v2_appointment set status='EXPIRED',decided_at=clock_timestamp() where id=?",order.get("appointment_id"));
   complete(order,"appointmentStudent",Map.of("adjustmentAccepted",false),null);
   db.update("insert into public.v2_order_event(order_id,action,note) values (?,'APPOINTMENT_EXPIRED','确认已超时，待重新安排')",order.get("id"));
  }
 }
 @Transactional public Object start(long id,Map<String,Object>b){keys(b,"version");lock();var o=order(id,true);version(o,b);require(o,"START_REPAIR");complete(o,"startRepair",Map.of(),null);event(o,"REPAIR_STARTED","",Map.of("round",o.get("round_no")));return detail(id);}
 @Transactional public Object result(long id,Map<String,Object>b){keys(b,"version","description","materials");lock();var o=order(id,true);version(o,b);require(o,"SUBMIT_RESULT");String desc=text(b.get("description"),2000);Object raw=b.getOrDefault("materials",List.of());if(!(raw instanceof List<?> materials)||materials.size()>20)throw fail(400);var used=materials.stream().map(this::materialSnapshot).toList();long record=db.queryForObject("insert into public.repair_record(order_id,repairer_id,description) values (?,?,?) returning id",Long.class,id,actor().user().id(),desc);complete(o,"repairWork",Map.of("workOutcome","RESULT"),null);event(o,"RESULT_SUBMITTED","",Map.of("recordId",Long.toString(record),"round",o.get("round_no"),"materials",used));return detail(id);}
 Map<String,Object> materialSnapshot(Object input){
  if(!(input instanceof Map<?,?> row)||!Set.of("name","quantity","partId","spec","unit","version").containsAll(row.keySet()))throw fail(400);
  if(!(row.get("quantity") instanceof Number number))throw fail(400);
  var quantity=new BigDecimal(number.toString());
  if(quantity.signum()<=0||quantity.compareTo(new BigDecimal("100000"))>0||quantity.scale()>3)throw fail(400);
  var result=new LinkedHashMap<String,Object>();
  if(row.containsKey("partId")){
   var parts=db.queryForList("select id,name,spec,unit,version from public.repair_part where id=? and enabled and version=?",id(row.get("partId")),integer(row.get("version"),0,Integer.MAX_VALUE));
   if(parts.isEmpty())throw fail(409);
   result.putAll(view(parts.getFirst()));
   result.put("partId",result.remove("id"));
  }else{
   result.put("name",text(row.get("name"),100));
   for(String field:List.of("spec","unit"))if(row.containsKey(field)&&!"".equals(row.get(field)))result.put(field,text(row.get(field),field.equals("unit")?10:80));
  }
  result.put("quantity",quantity);
  return result;
 }
 @Transactional public Object exception(long id,Map<String,Object>b){keys(b,"version","type","reason","material");lock();var o=order(id,true);version(o,b);require(o,"REPORT_EXCEPTION");String kind=text(b.get("type"),30);if(!Set.of("UNABLE_ENTRY","MISSING_MATERIAL","REASSIGN").contains(kind))throw fail(400);var details=new HashMap<String,Object>();
 details.put("type",kind);
 String reason;
 if(b.containsKey("material")){
  if(!kind.equals("MISSING_MATERIAL"))throw fail(400);
  var material=materialSnapshot(b.get("material"));
  details.put("material",material);
  reason=material.get("name")+" "+material.getOrDefault("spec","")+" × "+material.get("quantity")+material.getOrDefault("unit","");
  if(b.containsKey("reason"))reason+="。"+text(b.get("reason"),500);
 }else reason=text(b.get("reason"),1000);
 complete(o,"repairWork",Map.of("workOutcome","EXCEPTION"),null);event(o,"EXCEPTION_REPORTED",reason,details);return detail(id);}
 @Transactional public Object handleException(long id,Map<String,Object>b){keys(b,"version","decision","reason");lock();var o=order(id,true);version(o,b);require(o,"HANDLE_EXCEPTION");String decision=text(b.get("decision"),20);if(!Set.of("RESUME","REASSIGN").contains(decision))throw fail(400);String reason=text(b.get("reason"),1000);if(decision.equals("REASSIGN")){db.update("update public.v2_appointment set status='CANCELED' where order_id=? and status in ('PROPOSED','CONFIRMED')",id);db.update("update public.repair_order set repairer_id=null where id=?",id);}complete(o,"exceptionHandle",Map.of("reassign",decision.equals("REASSIGN")),null);event(o,"EXCEPTION_HANDLED",reason,Map.of("decision",decision));return detail(id);}
 @Transactional public Object accept(long id,Map<String,Object>b){keys(b,"version","accepted","reason");lock();var o=order(id,true);version(o,b);require(o,"ACCEPT");boolean yes=bool(b.get("accepted"));String reason=yes?optional(b,"reason",1000):text(b.get("reason"),1000);if(!yes)o.put("round_no",((Number)o.get("round_no")).intValue()+1);complete(o,"studentAccept",Map.of("acceptanceApproved",yes),"COMPLETED");event(o,yes?"ACCEPTED":"REWORK_REQUESTED",reason,Map.of("round",o.get("round_no")));return detail(id);}
 @Transactional public Object evaluate(long id,Map<String,Object>b){keys(b,"version","stars","comment");lock();var o=order(id,true);version(o,b);require(o,"EVALUATE");int stars=integer(b.get("stars"),1,5);String comment=optional(b,"comment",1000);db.update("insert into public.v2_evaluation(order_id,author_id,stars,comment) values (?,?,?,?)",id,actor().user().id(),stars,comment);db.update("update public.v2_order set version=version+1 where order_id=?",id);event(o,"EVALUATED","",Map.of("stars",stars));return detail(id);}
 @Transactional public Object saveWorker(long user,Map<String,Object>b,boolean self){keys(b,"version","baseBuildingId","capacity","skills","availability");lock();if(self){if(security.require("legacy:repairer").user().id()!=user||b.containsKey("skills")||b.containsKey("capacity")||b.containsKey("baseBuildingId"))throw fail(403);}else security.require("legacy:admin");var u=db.queryForList("select id from public.sys_user where id=? and enabled",user);if(u.isEmpty()||!new RbacRepository(db).permissions(user).contains("legacy:repairer"))throw fail(409);var rows=db.queryForList("select * from public.v2_worker where user_id=?",user);var old=rows.isEmpty()?null:rows.getFirst();if(old!=null)version(old,b);else if(integer(b.get("version"),0,Integer.MAX_VALUE)!=0)throw fail(409);
 var ss=tree(encode(b.getOrDefault("skills",old==null?List.of():tree(old.get("skills")))));if(!ss.isArray()||ss.size()>100)throw fail(400);var unique=new HashSet<Long>();for(var s:ss){long item=id(s.path("itemId").asText());if(!unique.add(item)||!s.path("level").isInt()||s.path("level").asInt()<1||s.path("level").asInt()>5||db.queryForObject("select count(*) from public.repair_item where id=? and enabled",Integer.class,item)!=1)throw fail(400);}
 var windows=tree(encode(b.getOrDefault("availability",old==null?List.of():tree(old.get("availability")))));if(!windows.isArray()||windows.size()>50)throw fail(400);var checked=new ArrayList<OffsetDateTime[]>();for(var w:windows){var start=time(w.path("startAt").asText());var end=time(w.path("endAt").asText());if(!start.isBefore(end)||Duration.between(start,end).toDays()>90)throw fail(400);for(var previous:checked)if(start.isBefore(previous[1])&&end.isAfter(previous[0]))throw fail(400);checked.add(new OffsetDateTime[]{start,end});}
 for(var a:db.queryForList("select a.start_at,a.end_at from public.v2_appointment a join public.repair_order o on o.id=a.order_id where a.repairer_id=? and (a.status='CONFIRMED' or (a.status='PROPOSED' and a.confirm_by>current_timestamp)) and a.end_at>current_timestamp and o.status not in ('COMPLETED','REJECTED')",user)){boolean fits=false;for(var w:checked)if(!time(a.get("start_at")).isBefore(w[0])&&!time(a.get("end_at")).isAfter(w[1]))fits=true;if(!fits)throw fail(409);}
 int capacity=b.containsKey("capacity")?integer(b.get("capacity"),1,20):old==null?3:((Number)old.get("capacity")).intValue();Long building=b.containsKey("baseBuildingId")?(b.get("baseBuildingId")==null?null:id(b.get("baseBuildingId"))):old==null||old.get("base_building_id")==null?null:((Number)old.get("base_building_id")).longValue();if(building!=null&&db.queryForObject("select count(*) from public.building where id=? and enabled",Integer.class,building)!=1)throw fail(400);
 db.update("insert into public.v2_worker(user_id,base_building_id,skills,availability,capacity) values (?,?,?::jsonb,?::jsonb,?) on conflict(user_id) do update set base_building_id=excluded.base_building_id,skills=excluded.skills,availability=excluded.availability,capacity=excluded.capacity,version=v2_worker.version+1",user,building,encode(ss),encode(windows),capacity);audit.record(actor().user().id(),"WORKER_PROFILE_SAVED","SYS_USER",user,Map.of());return view(workerProfile(user));}
 @Transactional(readOnly=true) public Object workers(boolean self,int page,int size){if(self){long id=security.require("legacy:repairer").user().id();var out=view(workerProfile(id));out.put("appointments",db.queryForList("select a.* from public.v2_appointment a join public.repair_order o on o.id=a.order_id where a.repairer_id=? and a.status='CONFIRMED' and o.status not in ('COMPLETED','REJECTED') order by a.start_at limit 100",id).stream().map(this::view).toList());return out;}security.require("legacy:admin");var req=new V2Page.Request(page,size);return new V2Page<>(db.queryForList("select w.*,u.real_name,(select count(*) from public.repair_order o join public.v2_order v on v.order_id=o.id where o.repairer_id=w.user_id and o.status not in ('COMPLETED','REJECTED')) as active_load from public.v2_worker w join public.sys_user u on u.id=w.user_id where u.enabled order by w.user_id limit ? offset ?",size,req.offset()).stream().map(this::view).toList(),page,size,db.queryForObject("select count(*) from public.v2_worker w join public.sys_user u on u.id=w.user_id where u.enabled",Long.class));}
 @Transactional(readOnly=true) public Object recommendations(long id){security.require("legacy:admin");var o=order(id,false);var snap=tree(o.get("snapshot"));var choices=new ArrayList<Map<String,Object>>();var excluded=new ArrayList<Map<String,Object>>();var candidates=db.queryForList("select w.*,u.real_name,b.campus_id from public.v2_worker w join public.sys_user u on u.id=w.user_id left join public.building b on b.id=w.base_building_id where u.enabled order by w.user_id limit 201");if(candidates.size()>200)throw fail(409);for(var w:candidates){long user=((Number)w.get("user_id")).longValue();String reason=null;int level=skill(w,snap.path("itemId").asText());int load=load(user);OffsetDateTime[] slot=null;if(!new RbacRepository(db).permissions(user).contains("legacy:repairer"))reason="ACCOUNT_PERMISSION";else if(level==0)reason="SKILL_MISMATCH";else if(load>=((Number)w.get("capacity")).intValue())reason="CAPACITY";else if((slot=available(w,snap,id,true))==null)reason="TIME_CONFLICT";if(reason!=null){excluded.add(Map.of("repairerId",Long.toString(user),"reason",reason));continue;}var loc=snap.path("addressSnapshot").path("location");double skillScore=level*20,loadScore=100.0/(1+load),locationScore=Objects.toString(w.get("base_building_id"),"").equals(loc.path("buildingId").asText())?100:Objects.toString(w.get("campus_id"),"").equals(loc.path("campusId").asText())?60:20;var c=new LinkedHashMap<String,Object>();c.put("repairerId",Long.toString(user));c.put("realName",w.get("real_name"));c.put("score",Math.round((skillScore*.5+loadScore*.3+locationScore*.2)*100)/100.0);c.put("components",Map.of("skill",skillScore,"load",loadScore,"location",locationScore));c.put("activeLoad",load);c.put("suggestedStart",slot[0].toString());c.put("suggestedEnd",slot[1].toString());choices.add(c);}choices.sort(Comparator.<Map<String,Object>>comparingDouble(x->((Number)x.get("score")).doubleValue()).reversed().thenComparing(x->x.get("repairerId").toString()));return Map.of("candidates",choices.stream().limit(3).toList(),"excluded",excluded,"weights",Map.of("skill",.5,"load",.3,"location",.2),"adminConfirmationRequired",true);}
 @Transactional(readOnly=true) public Object workflow(long id){var o=order(id,false);var h=engine.getHistoryService().createHistoricProcessInstanceQuery().processInstanceId(o.get("process_instance_id").toString()).singleResult();if(h==null)throw fail(409);var active=tasks(o).stream().map(t->Map.of("id",t.getId(),"node",t.getTaskDefinitionKey(),"name",t.getName(),"assignee",Objects.toString(t.getAssignee(),""))).toList();var history=engine.getHistoryService().createHistoricActivityInstanceQuery().processInstanceId(h.getId()).orderByHistoricActivityInstanceStartTime().asc().listPage(0,201);return Map.of("mode","FLOWABLE_V2","processInstanceId",h.getId(),"processDefinitionId",h.getProcessDefinitionId(),"stage",o.get("stage"),"ended",h.getEndTime()!=null,"tasks",active,"allowedActions",actions(o),"activities",history.stream().limit(200).map(a->{var x=new LinkedHashMap<String,Object>();x.put("node",a.getActivityId());x.put("type",a.getActivityType());x.put("startedAt",a.getStartTime());x.put("endedAt",a.getEndTime());return x;}).toList(),"historyTruncated",history.size()>200);}
 @Transactional(readOnly=true) public byte[] bpmn(long id){var o=order(id,false);try(var in=engine.getRepositoryService().getProcessModel(o.get("process_definition_id").toString())){return in.readAllBytes();}catch(java.io.IOException e){throw new IllegalStateException(e);}}
 @Transactional(readOnly=true) public Object events(long id,int page,int size){order(id,false);var req=new V2Page.Request(page,size);return new V2Page<>(db.queryForList("select * from public.v2_order_event where order_id=? order by id limit ? offset ?",id,size,req.offset()).stream().map(this::view).toList(),page,size,db.queryForObject("select count(*) from public.v2_order_event where order_id=?",Long.class,id));}
 @Transactional(readOnly=true) public Object inbox(int page,int size,LocalDate start,LocalDate end,boolean oldest){var req=new V2Page.Request(page,size);var a=actor();var filters=new ArrayList<String>();if(admin(a))filters.add("t.task_def_key_ in ('review','assign','exceptionHandle')");if(a.permissions().contains("legacy:repairer"))filters.add("(o.repairer_id="+a.user().id()+" and t.assignee_='"+a.user().id()+"' and t.task_def_key_ in ('appointmentRepairer','startRepair','repairWork'))");if(a.permissions().contains("draft:own"))filters.add("(o.student_id="+a.user().id()+" and t.assignee_='"+a.user().id()+"' and t.task_def_key_ in ('appointmentStudent','studentAccept'))");String f=filters.isEmpty()?"false":"("+String.join(" or ",filters)+")";var params=new ArrayList<Object>();f+=dateFilter(start,end,params);long offset=req.offset();String from=" from public.act_ru_task t join public.repair_order o on o.process_instance_id=t.proc_inst_id_ join public.v2_order v on v.order_id=o.id where "+f;long total=db.queryForObject("select count(*)"+from,Long.class,params.toArray());params.add(size);params.add(offset);return new V2Page<>(db.queryForList("select t.id_ as task_id,t.task_def_key_ as node,t.name_ as name,o.id as order_id,o.title,o.created_at,v.stage,v.version,"+TIME_COLUMNS+",(v.snapshot #>> '{itemSnapshot,needsClassification}') is not distinct from 'true' as needs_classification"+from+" order by "+timeSort(oldest)+",t.id_ limit ? offset ?",params.toArray()).stream().map(this::view).toList(),page,size,total);}

 private static final String TIME_COLUMNS="""
   (select max(e.created_at) from public.v2_order_event e where e.order_id=o.id
    and e.action in ('SUBMITTED','REVIEWED','ASSIGNED','APPOINTMENT_AUTO_SCHEDULED','APPOINTMENT_NOTIFIED',
    'APPOINTMENT_PROPOSED','APPOINTMENT_DECIDED','REPAIR_STARTED','EXCEPTION_REPORTED','EXCEPTION_HANDLED',
    'RESULT_SUBMITTED','REWORK_REQUESTED','ACCEPTED')) as stage_since,
   (select a.start_at from public.v2_appointment a where a.order_id=o.id and a.repairer_id=o.repairer_id
    and a.status='CONFIRMED' and v.stage='START' order by a.id desc limit 1) as visit_at
   """;
 private String timeSort(boolean oldest){return oldest?"o.created_at asc,o.id asc":"o.created_at desc,o.id desc";}
 private String dateFilter(LocalDate from,LocalDate to,List<Object> args){
   if(from!=null && to!=null && from.isAfter(to))throw fail(400);
   String sql="";
   if(from!=null){sql+=" and o.created_at>=?";args.add(from.atStartOfDay());}
   if(to!=null){sql+=" and o.created_at<?";args.add(to.plusDays(1).atStartOfDay());}
   return sql;
 }
 @Transactional(readOnly=true) public Object stats(LocalDate from,LocalDate to){
   security.require("legacy:admin");
   var args=new ArrayList<Object>();
   String base=" from public.v2_order v join public.repair_order o on o.id=v.order_id where true"+dateFilter(from,to,args);
   var timings=db.queryForMap("with selected as (select o.id,o.created_at"+base+"""
      ), milestones as (
        select s.id,coalesce(min(e.created_at) filter(where action='SUBMITTED'),s.created_at at time zone 'Asia/Shanghai') as submitted,
          min(e.created_at) filter(where action='REVIEWED') as reviewed,
          min(e.created_at) filter(where action='ASSIGNED') as assigned,
          max(e.created_at) filter(where action='ACCEPTED') as accepted
        from selected s join public.v2_order_event e on s.id=e.order_id group by s.id,s.created_at
      ), rounds as (
        select min(e.created_at) filter(where action='REPAIR_STARTED') as started,
          max(e.created_at) filter(where action='RESULT_SUBMITTED') as finished
        from selected s join public.v2_order_event e on s.id=e.order_id
        where action in ('REPAIR_STARTED','RESULT_SUBMITTED') and details->>'round' is not null
        group by s.id,e.details->>'round'
      )
      select avg(extract(epoch from reviewed-submitted)) filter(where reviewed>=submitted) as response,
        avg(extract(epoch from assigned-reviewed)) filter(where assigned>=reviewed) as dispatch,
        avg(extract(epoch from accepted-submitted)) filter(where accepted>=submitted) as cycle,
        (select avg(extract(epoch from finished-started)) from rounds where finished>=started) as repair
      from milestones
      """,args.toArray());
   return Map.of("timings",timings,
     "byStage",db.queryForList("select v.stage,count(*) as count"+base+" group by v.stage order by v.stage",args.toArray()),
     "total",db.queryForObject("select count(*)"+base,Long.class,args.toArray()),
     "ratings",db.queryForMap("select count(*) as count,coalesce(avg(stars),0) as average from public.v2_evaluation where order_id in (select o.id"+base+")",args.toArray()));
 }



 @Transactional(readOnly=true) public Object images(long id){var o=order(id,false);return db.queryForList("select i.id,i.content_type,i.width,i.height,i.byte_size from public.private_image i join public.draft_revision_image b on b.image_id=i.id where b.revision_id=? order by b.position",o.get("revision_id")).stream().map(r->{var v=view(r);v.put("contentUrl","/api/v2/orders/"+id+"/images/"+r.get("id")+"/content");return v;}).toList();}
 @Transactional public Object saveOwnAvailability(Map<String,Object>b){return saveWorker(security.require("legacy:repairer").user().id(),b,true);}

 @Transactional(readOnly=true) public Object records(long id,int page,int size,boolean appointments){order(id,false);var req=new V2Page.Request(page,size);String table=appointments?"v2_appointment":"repair_record";String query=appointments?APPOINTMENT_HISTORY+" where a.order_id=? order by a.id desc":"select * from public.repair_record where order_id=? order by id desc";return new V2Page<>(db.queryForList(query+" limit ? offset ?",id,size,req.offset()).stream().map(this::view).toList(),page,size,db.queryForObject("select count(*) from public."+table+" where order_id=?",Long.class,id));}
}