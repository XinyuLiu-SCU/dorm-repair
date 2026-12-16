package com.dormrepair.v2.identity;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.util.AopTestUtils;
import com.dormrepair.v2.platform.migration.V2DatabaseTarget;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@org.springframework.context.annotation.Import(CatalogSqlCounterConfiguration.class)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"v2-test","v2-core"})
@EnabledIfSystemProperty(named="flowable.v2B",matches="true")
@DirtiesContext
class CoreHttpTest {
 private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();
 private static final AtomicInteger REQUESTS=new AtomicInteger();
 private static final AtomicInteger PORT=new AtomicInteger();
 private static final String SECRET=random();
 private static String random(){byte[] b=new byte[32];new java.security.SecureRandom().nextBytes(b);return Base64.getEncoder().encodeToString(b);}
 @DynamicPropertySource static void env(DynamicPropertyRegistry r){r.add("spring.datasource.url",()->"jdbc:postgresql://127.0.0.1:5432/dorm_repair_v2_test_core");r.add("V2_DB_USER",()->System.getenv().getOrDefault("V2_DB_USER","postgres"));r.add("V2_DB_PASSWORD",()->System.getenv().getOrDefault("V2_DB_PASSWORD",""));r.add("V2_JWT_SECRET",()->SECRET);}
 @LocalServerPort int port;
 @MockitoSpyBean JdbcTemplate jdbc;
 @Autowired javax.sql.DataSource dataSource;
 @Autowired PlatformTransactionManager transactionManager;
 @Autowired ObjectMapper json;
 @Autowired PasswordEncoder passwords;
 @Autowired JwtEncoder encoder;
 @MockitoSpyBean SecurityAudit audit;
 SecurityAudit auditTarget;
 String admin;String adminName;String password;long adminId;
 record Reply(int status,JsonNode body,java.net.http.HttpHeaders headers){}
 Reply raw(String method,String path,String token,Object body)throws Exception{
  var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(java.time.Duration.ofSeconds(20));
  if(token!=null)b.header("Authorization","Bearer "+token);b.header("X-Request-Id","rbac_http_test_"+REQUESTS.incrementAndGet());
  if(body!=null)b.header("Content-Type","application/json");b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
  var r=HTTP.send(b.build(),HttpResponse.BodyHandlers.ofString());return new Reply(r.statusCode(),json.readTree(r.body()),r.headers());
 }
 JsonNode call(String method,String path,String token,Object body,int status)throws Exception{var r=raw(method,path,token,body);assertEquals(status,r.status(),method+" "+path);return r.body();}
 String login(String username,String password)throws Exception{return call("POST","/api/v2/auth/login",null,Map.of("username",username,"password",password),200).get("accessToken").asText();}
 long roleId(String code){return jdbc.queryForObject("select id from public.sys_role where code=?",Long.class,code);}
 long userVersion(long id){return jdbc.queryForObject("select version from public.sys_user where id=?",Long.class,id);}
 long roleVersion(long id){return jdbc.queryForObject("select version from public.sys_role where id=?",Long.class,id);}
 long authVersion(long id){return jdbc.queryForObject("select auth_version from public.sys_user where id=?",Long.class,id);}
 long managerCount(){return new RbacRepository(jdbc).managers();}
 String newUsername(){return "b_"+UUID.randomUUID().toString().replace("-","");}
 Set<String> allPermissions(){return new TreeSet<>(jdbc.queryForList("select code from public.sys_permission where available",String.class));}
 long createRole(Set<String> permissions)throws Exception{return Long.parseLong(call("POST","/api/v2/roles",admin,Map.of("code","R_"+UUID.randomUUID().toString().replace("-","").toUpperCase(),"name","Synthetic role","permissionCodes",permissions),200).get("id").asText());}
 record Account(long id,String username,String token){}
 Account createUser(List<Long> roles,String legacy)throws Exception{
  String name=newUsername();var dto=call("POST","/api/v2/users",admin,Map.of("username",name,"password",password,"realName","Synthetic user","phone","TEST-000","legacyRole",legacy,"roleIds",roles.stream().map(String::valueOf).toList()),200);
  assertTrue(dto.get("id").isTextual());return new Account(Long.parseLong(dto.get("id").asText()),name,login(name,password));
 }
 @Autowired org.flowable.engine.ProcessEngine engine;
 @BeforeEach void fixtures()throws Exception{
  for(var p:engine.getRuntimeService().createProcessInstanceQuery().list()){engine.getRuntimeService().deleteProcessInstance(p.getId(),"Synthetic test reset");}
  for(var p:engine.getHistoryService().createHistoricProcessInstanceQuery().list()){engine.getHistoryService().deleteHistoricProcessInstance(p.getId());}
  jdbc.execute("truncate public.v2_announcement,public.v2_message_read,public.v2_order_event,public.v2_evaluation,public.v2_appointment,public.v2_worker,public.v2_order restart identity cascade");
  PORT.set(port);auditTarget=AopTestUtils.getUltimateTargetObject(audit);reset(auditTarget);
  new TransactionTemplate(transactionManager).execute(status->{
   jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>)c->{V2DatabaseTarget.requireTestReset(c);if(!c.getCatalog().equals("dorm_repair_v2_test_core"))throw new IllegalStateException("Wrong fixture database");return null;});
   jdbc.queryForObject("select guard_key from public.system_guard where guard_key='rbac-admin' for update",String.class);
   jdbc.execute("truncate public.draft_revision_image,public.private_image,public.repair_draft_revision,public.repair_draft,public.user_address,public.room_resident restart identity cascade");jdbc.execute("truncate public.facility,public.facility_type_repair_item,public.facility_type,public.repair_item,public.room,public.building_floor,public.building,public.campus restart identity cascade");jdbc.update("delete from public.repair_category where parent_id is not null");jdbc.update("update public.repair_category set enabled=true,version=0");jdbc.execute("truncate public.audit_event");jdbc.update("update public.system_guard set initialized_user_id=null,version=0");
   jdbc.update("delete from public.repair_record");jdbc.update("delete from public.repair_order_legacy");jdbc.update("delete from public.repair_order");jdbc.update("delete from public.sys_user_role");jdbc.update("delete from public.sys_user");
   jdbc.update("delete from public.sys_role_permission");jdbc.update("delete from public.sys_role where code not in ('STUDENT','REPAIRER','ADMIN')");jdbc.update("update public.sys_role set enabled=true,version=0");
   jdbc.update("insert into public.sys_role_permission(role_id,permission_id) select r.id,p.id from public.sys_role r cross join public.sys_permission p where r.code='ADMIN'");
   jdbc.update("insert into public.sys_role_permission(role_id,permission_id) select r.id,p.id from public.sys_role r cross join public.sys_permission p where r.code in ('STUDENT','REPAIRER') and (p.code in ('profile:read','profile:write','profile:password') or (r.code='STUDENT' and p.code='legacy:student') or (r.code='REPAIRER' and p.code='legacy:repairer'))");return null;
  });
  password=UUID.randomUUID().toString();adminName=newUsername();var result=BootstrapAdministrator.initializeForTest(dataSource,passwords,adminName,password);adminId=Long.parseLong(result.userId());admin=login(adminName,password);
 }
 @AfterAll static void summary()throws Exception{java.nio.file.Files.writeString(java.nio.file.Path.of("target/CORE-http-summary.json"),"{\"transport\":\"real HTTP and PostgreSQL\",\"requests\":"+REQUESTS.get()+",\"port\":"+PORT.get()+",\"database\":\"dorm_repair_v2_test_core\"}");}

 JsonNode create(String kind,Map<String,Object> body)throws Exception{return call("POST","/api/v2/catalog/admin/"+kind,admin,body,200);}
 String root(){return jdbc.queryForObject("select id::text from public.repair_category where code='WATER'",String.class);}
 JsonNode category(String name,String parent)throws Exception{return create("categories",Map.of("code",name,"name",name,"parentId",parent));}
 JsonNode item(String name)throws Exception{return create("items",Map.of("code",name,"name",name,"categoryId",root(),"estimatedMinutes",30,"isQuick",true));}
 JsonNode campus()throws Exception{return create("campuses",Map.of("code",newUsername(),"name",newUsername()));}
 JsonNode building(String campus)throws Exception{return create("buildings",Map.of("code",newUsername(),"name",newUsername(),"campusId",campus));}
 record Asset(String id,String payload){}
 Asset asset()throws Exception{var c=campus();var b=building(c.get("id").asText());var t=create("facility-types",Map.of("code",newUsername(),"name","Synthetic tap"));var i=item(newUsername());call("PUT","/api/v2/catalog/admin/facility-types/"+t.get("id").asText()+"/items",admin,Map.of("version",0,"itemIds",List.of(i.get("id").asText())),200);var f=create("facilities",Map.of("assetNo",newUsername(),"name","Synthetic public tap","facilityTypeId",t.get("id").asText(),"buildingId",b.get("id").asText(),"publicZone","Synthetic lobby"));String id=f.get("id").asText();return new Asset(id,call("GET","/api/v2/catalog/admin/facilities/"+id+"/qr",admin,null,200).get("payload").asText());}

 Account student()throws Exception{return createUser(List.of(createRole(Set.of("address:own","residency:own","draft:own","facility:read","category:read","space:read"))),"STUDENT");}
 JsonNode room(String kind)throws Exception{var c=campus();var b=building(c.get("id").asText());var fl=create("floors",Map.of("buildingId",b.get("id").asText(),"floorNo",1,"name","Synthetic floor"));return create("rooms",Map.of("floorId",fl.get("id").asText(),"roomNo",newUsername(),"name","Synthetic room","kind",kind));}
 JsonNode address(Account u,String room)throws Exception{return call("POST","/api/v2/addresses",u.token(),Map.of("roomId",room,"contactName","Synthetic contact","phone","00000000000"),200);}
 JsonNode grant(Account u,String room,String from,String to)throws Exception{return call("POST","/api/v2/residencies",admin,Map.of("userId",Long.toString(u.id()),"roomId",room,"validFrom",from,"validTo",to),200);}
 JsonNode grant(Account u,String room)throws Exception{return grant(u,room,java.time.OffsetDateTime.now().minusDays(1).toString(),java.time.OffsetDateTime.now().plusDays(1).toString());}
 String baseAddress(){return "/api/v2/addresses";}

 @Autowired com.dormrepair.v2.images.PrivateImageService imageService;
 java.nio.file.Path imageDirectory(){return (java.nio.file.Path)org.springframework.test.util.ReflectionTestUtils.getField((Object)org.springframework.test.util.AopTestUtils.getUltimateTargetObject(imageService),"root");}
 long fileCount()throws Exception{try(var paths=java.nio.file.Files.list(imageDirectory())){return paths.count();}}
 byte[] fixture(String ext)throws Exception{return new org.springframework.core.io.ClassPathResource("images/synthetic."+ext).getInputStream().readAllBytes();}
 JsonNode upload(String token,byte[] bytes,String filename,int status)throws Exception{String boundary="SyntheticBoundary"+UUID.randomUUID().toString().replace("-","");var out=new java.io.ByteArrayOutputStream();out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+filename+"\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));out.write(bytes);out.write(("\r\n--"+boundary+"--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));var builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v2/images")).header("Content-Type","multipart/form-data; boundary="+boundary);if(token!=null)builder.header("Authorization","Bearer "+token);var response=HTTP.send(builder.POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build(),HttpResponse.BodyHandlers.ofString());assertEquals(status,response.statusCode());return json.readTree(response.body());}
 byte[] content(String token,String id,int status)throws Exception{var response=HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v2/images/"+id+"/content")).header("Authorization","Bearer "+token).build(),HttpResponse.BodyHandlers.ofByteArray());assertEquals(status,response.statusCode());assertEquals("no-store",response.headers().firstValue("Cache-Control").orElseThrow());return response.body();}
 record Scenario(Account student,Account worker,JsonNode order,String item,String building,String draft,String revision){}
 Scenario scenario(boolean window)throws Exception{
  var u=student();var w=createUser(List.of(roleId("REPAIRER")),"REPAIRER");var asset=asset();long fid=Long.parseLong(asset.id());String item=jdbc.queryForObject("select item_id::text from public.facility_type_repair_item where type_id=(select facility_type_id from public.facility where id=?)",String.class,fid);String building=jdbc.queryForObject("select building_id::text from public.facility where id=?",String.class,fid);
  var now=java.time.OffsetDateTime.now().plusDays(1);call("PUT","/api/v2/workers/"+w.id(),admin,Map.of("version",0,"baseBuildingId",building,"skills",List.of(Map.of("itemId",item,"level",5)),"availability",List.of(Map.of("startAt",now.toString(),"endAt",now.plusDays(7).toString()))),200);
  var body=new HashMap<String,Object>();body.put("itemId",item);body.put("facilityId",asset.id());body.put("description","Synthetic damaged tap");body.put("contactName","Synthetic contact");body.put("phone","00000000000");if(window){body.put("timeMode","WINDOW");body.put("windowStart",now.plusHours(2).toString());body.put("windowEnd",now.plusHours(4).toString());}
  var d=call("POST","/api/v2/drafts",u.token(),body,200);var revision=call("GET","/api/v2/drafts/"+d.path("id").asText(),u.token(),null,200).path("revision").path("id").asText();var o=call("POST","/api/v2/drafts/"+d.path("id").asText()+"/submit",u.token(),Map.of("version",1,"revisionId",revision),200);return new Scenario(u,w,o,item,building,d.path("id").asText(),revision);
 }
 JsonNode op(Scenario s,String action,String token,Map<String,Object>body,int status)throws Exception{var b=new HashMap<>(body);var o=call("GET","/api/v2/orders/"+s.order().path("id").asText(),s.student().token(),null,200);b.put("version",o.path("version").asInt());return call("POST","/api/v2/orders/"+o.path("id").asText()+"/"+action,token,b,status);}
 JsonNode assign(Scenario s)throws Exception{op(s,"review",admin,Map.of("approved",true),200);return op(s,"assign",admin,Map.of("repairerId",Long.toString(s.worker().id())),200);}
 JsonNode appointment(Scenario s,int days,boolean... presence)throws Exception{var start=java.time.OffsetDateTime.now().plusDays(days).plusHours(1);return op(s,"appointment",s.worker().token(),Map.of("startAt",start.toString(),"endAt",start.plusHours(1).toString(),"reason","Synthetic scheduling change","needsStudentPresence",presence.length>0&&presence[0]),200);}

 @Test void studentWindowAutomaticallySchedulesAndChangesRequireConfirmation()throws Exception{
  var s=scenario(true);var assigned=assign(s);assertEquals("START",assigned.path("stage").asText());
  assertEquals("CONFIRMED",assigned.path("appointments").get(0).path("status").asText());
  var start=java.time.OffsetDateTime.now().plusDays(3);
  op(s,"appointment",s.worker().token(),Map.of("startAt",start.toString(),"endAt",start.plusHours(1).toString()),400);
  assertEquals("START",call("GET","/api/v2/orders/"+s.order().path("id").asText(),s.student().token(),null,200).path("stage").asText());
  assertEquals("APPOINTMENT",appointment(s,3,true).path("stage").asText());
  op(s,"start",s.worker().token(),Map.of(),409);
  assertEquals("START",op(s,"appointment/decision",s.student().token(),Map.of("accepted",true),200).path("stage").asText());
  op(s,"start",s.worker().token(),Map.of(),200);
 }
 @Test void publicRescheduleIsNotifiedAndStudentCanFlagConflict()throws Exception{
  var s=scenario(true);assign(s);
  var changed=appointment(s,3);
  assertEquals("START",changed.path("stage").asText());
  assertFalse(changed.path("studentName").asText().isBlank());
  assertFalse(changed.path("repairerName").asText().isBlank());
  var latest=changed.path("appointments").get(0);
  assertEquals("CONFIRMED",latest.path("status").asText());
  assertTrue(latest.path("notificationOnly").asBoolean());
  assertTrue(latest.path("confirmBy").isNull());
  assertFalse(latest.path("previousStartAt").asText().isBlank());
  assertEquals(changed.path("repairerName"),latest.path("proposerName"));
  var history=call("GET","/api/v2/orders/"+changed.path("id").asText()+"/appointments",admin,null,200);
  assertEquals(latest.path("id"),history.path("items").get(0).path("id"));
  var declined=op(s,"appointment/decision",s.student().token(),Map.of("accepted",false,"reason","Student unavailable"),200);
  assertEquals("APPOINTMENT",declined.path("stage").asText());
  assertEquals("DECLINED",declined.path("appointments").get(0).path("status").asText());
  assertEquals(changed.path("studentName"),declined.path("appointments").get(0).path("deciderName"));
 }
 @Autowired com.dormrepair.v2.core.CoreService coreService;
 @Test void deadlineReleasesPendingAppointmentAndKeepsTheOrder()throws Exception{
  var s=scenario(true);assign(s);
  var proposed=appointment(s,3,true);
  String id=proposed.path("id").asText();
  assertTrue(proposed.path("appointments").get(0).hasNonNull("confirmBy"));
  op(s,"appointment/remind",s.worker().token(),Map.of(),403);
  assertTrue(op(s,"appointment/remind",admin,Map.of(),200).path("appointments").get(0).hasNonNull("remindedAt"));
  op(s,"appointment/remind",admin,Map.of(),409);
  jdbc.update("update v2_appointment set confirm_by=clock_timestamp()-interval '1 second' where order_id=? and status='PROPOSED'",Long.parseLong(id));
  op(s,"appointment/decision",s.student().token(),Map.of("accepted",true),409);
  coreService.expireAppointments();
  coreService.expireAppointments();
  var order=call("GET","/api/v2/orders/"+id,s.worker().token(),null,200);
  assertEquals("APPOINTMENT",order.path("stage").asText());
  assertEquals("EXPIRED",order.path("appointments").get(0).path("status").asText());
  assertEquals("PROPOSE_APPOINTMENT",order.path("allowedActions").get(0).asText());
  assertEquals(1,jdbc.queryForObject("select count(*) from v2_order_event where order_id=? and action='APPOINTMENT_EXPIRED'",Integer.class,Long.parseLong(id)));
 }
 @Test void unknownFacilityFaultRequiresClassificationBeforeDispatch()throws Exception{
  var s=scenario(false);var student=s.student().token();
  String facility=jdbc.queryForObject("select facility_id::text from repair_draft_revision where id=?",String.class,Long.parseLong(s.revision()));
  String category=jdbc.queryForObject("select category_id::text from repair_item where id=?",String.class,Long.parseLong(s.item()));
  var draft=call("POST","/api/v2/drafts",student,Map.of("facilityId",facility,"categoryId",category,"needsClassification",true,"customItemName","Water under the fixture","description","Water under the fixture","contactName","Student","phone","00000000000"),200);
  assertTrue(draft.path("complete").asBoolean());String base="/api/v2/drafts/"+draft.path("id").asText();
  var revision=call("GET",base,student,null,200).path("revision");
  var order=call("POST",base+"/submit",student,Map.of("version",1,"revisionId",revision.path("id").asText()),200);
  assertTrue(order.path("snapshot").path("itemSnapshot").path("needsClassification").asBoolean());
  assertEquals(category,order.path("snapshot").path("categoryId").asText());
  assertEquals("Water under the fixture",order.path("title").asText());
  assertTrue(call("GET","/api/v2/orders",student,null,200).path("items").get(0).path("needsClassification").asBoolean());
  var unknown=new Scenario(s.student(),s.worker(),order,s.item(),s.building(),draft.path("id").asText(),revision.path("id").asText());
  op(unknown,"review",admin,Map.of("approved",true),400);
  var classified=op(unknown,"review",admin,Map.of("approved",true,"itemId",s.item()),200);
  assertEquals("ASSIGN",classified.path("stage").asText());
  assertEquals(category,classified.path("snapshot").path("reportedCategory").path("id").asText());
  assertEquals("Water under the fixture",classified.path("snapshot").path("reportedItemName").asText());
  assertEquals(s.item(),classified.path("snapshot").path("itemId").asText());
  op(unknown,"assign",admin,Map.of("repairerId",Long.toString(s.worker().id())),200);
 }
 JsonNode partTotals(String id)throws Exception{
  for(var part:call("GET","/api/v2/parts",admin,null,200).path("parts"))
   if(id.equals(part.path("id").asText()))return part;
  throw new AssertionError("Missing part "+id);
 }
 @Test void partsPermissionsAndMaterialHistory()throws Exception{
  var s=scenario(false);
  String worker=s.worker().token();
  call("GET","/api/v2/parts",s.student().token(),null,403);
  call("POST","/api/v2/parts",worker,Map.of(),403);
  var types=call("GET","/api/v2/parts",worker,null,200).path("types");
  var input=new HashMap<String,Object>();
  input.put("name",newUsername());
  input.put("unit","piece");
  input.put("spec","40cm");
  input.put("typeIds",List.of(types.get(0).path("id").asText()));
  var id=call("POST","/api/v2/parts",admin,input,200).path("id").asText();
  assign(s);appointment(s,1);
  op(s,"start",worker,Map.of(),200);
  var material=Map.of("partId",id,"version",0,"quantity",2);
  op(s,"exception",worker,Map.of("type","MISSING_MATERIAL","material",material),200);
  assertEquals(2,partTotals(id).path("pendingTotals").path("piece").asInt());
  op(s,"exception/handle",admin,Map.of("decision","RESUME","reason","Ready"),200);
  assertTrue(partTotals(id).path("pendingTotals").isEmpty());
  var requested=op(s,"start",worker,Map.of(),200).path("requestedMaterials").get(0);
  assertEquals("40cm",requested.path("spec").asText());
  assertEquals(2,requested.path("quantity").asInt());
  op(s,"result",worker,Map.of("description","Done","materials",List.of(Map.of("partId",id,"version",0,"quantity",1))),200);
  input.put("id",id);input.put("version",0);input.put("enabled",false);input.put("spec","50cm");
  call("POST","/api/v2/parts",admin,input,200);
  var events=call("GET","/api/v2/orders/"+s.order().path("id").asText()+"/events",admin,null,200).path("items");
  var used=events.get(events.size()-1).path("details").path("materials").get(0);
  assertEquals("40cm",used.path("spec").asText());
  assertEquals(1,used.path("quantity").asInt());
  assertEquals(1,partTotals(id).path("usedTotals").path("piece").asInt());
 }
 @Test void normalRealProcessAndEvaluation()throws Exception{var s=scenario(false);String id=s.order().path("id").asText();assertFalse(s.order().path("processInstanceId").asText().isBlank());assertEquals("CONVERTED",jdbc.queryForObject("select state from repair_draft where id=?",String.class,Long.parseLong(s.draft())));assertEquals(1,call("GET","/api/v2/workflow/tasks",admin,null,200).path("total").asInt());var rec=call("GET","/api/v2/orders/"+id+"/recommendations",admin,null,200);assertEquals(1,rec.path("candidates").size());assertTrue(rec.path("adminConfirmationRequired").asBoolean());assign(s);assertEquals("START",appointment(s,1).path("stage").asText());op(s,"start",s.worker().token(),Map.of(),200);op(s,"result",s.worker().token(),Map.of("description","Replaced synthetic seal","materials",List.of(Map.of("name","Seal","quantity",2))),200);var completed=op(s,"acceptance",s.student().token(),Map.of("accepted",true),200);assertEquals("COMPLETED",completed.path("status").asText());assertEquals(1,completed.path("records").size());assertTrue(call("GET","/api/v2/orders/"+id+"/workflow",admin,null,200).path("ended").asBoolean());op(s,"evaluation",s.student().token(),Map.of("stars",5,"comment","Synthetic excellent"),200);op(s,"evaluation",s.student().token(),Map.of("stars",5),409);assertEquals(1,call("GET","/api/v2/statistics",admin,null,200).path("ratings").path("count").asInt());var response=HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v2/orders/"+id+"/bpmn")).header("Authorization","Bearer "+admin).GET().build(),HttpResponse.BodyHandlers.ofString());assertEquals(200,response.statusCode());assertTrue(response.body().contains("subProcess"));assertTrue(call("GET","/api/v2/orders/"+id+"/events",admin,null,200).path("total").asInt()>=8);}
 @Test void rejectionDuplicateAndCrossUserIsolation()throws Exception{var s=scenario(false);String id=s.order().path("id").asText();var other=student();call("GET","/api/v2/orders/"+id,other.token(),null,404);call("GET","/api/v2/orders",other.token(),null,200);call("GET","/api/v2/orders/"+id,null,null,401);op(s,"review",s.student().token(),Map.of("approved",true),403);call("POST","/api/v2/drafts/"+s.draft()+"/submit",s.student().token(),Map.of("version",1,"revisionId",s.revision()),409);var reject=op(s,"review",admin,Map.of("approved",false,"note","Synthetic rejected"),200);assertEquals("REJECTED",reject.path("status").asText());call("POST","/api/v2/orders/"+id+"/review",admin,Map.of("version",0,"approved",true),409);assertTrue(call("GET","/api/v2/orders/"+id+"/workflow",s.student().token(),null,200).path("ended").asBoolean());}
 @Test void adjustmentNegotiationAndTwoReworks()throws Exception{var s=scenario(true);assign(s);assertEquals("APPOINTMENT",appointment(s,2,true).path("stage").asText());assertEquals("appointmentStudent",call("GET","/api/v2/orders/"+s.order().path("id").asText()+"/workflow",s.student().token(),null,200).path("tasks").get(0).path("node").asText());op(s,"appointment/decision",s.student().token(),Map.of("accepted",false,"reason","Synthetic unavailable"),200);appointment(s,3,true);op(s,"appointment/decision",s.student().token(),Map.of("accepted",true),200);for(int round=1;round<=3;round++){op(s,"start",s.worker().token(),Map.of(),200);op(s,"result",s.worker().token(),Map.of("description","Synthetic repair round "+round),200);op(s,"acceptance",s.student().token(),round==3?Map.of("accepted",true):Map.of("accepted",false,"reason","Synthetic needs rework"),200);}var o=call("GET","/api/v2/orders/"+s.order().path("id").asText(),s.student().token(),null,200);assertEquals(3,o.path("roundNo").asInt());assertEquals(3,o.path("records").size());assertEquals("COMPLETED",o.path("status").asText());}
 @Test void exceptionResumeAndReassign()throws Exception{var s=scenario(false);assign(s);appointment(s,1);op(s,"start",s.worker().token(),Map.of(),200);op(s,"exception",s.worker().token(),Map.of("type","UNABLE_ENTRY","reason","Synthetic room inaccessible"),200);op(s,"exception/handle",admin,Map.of("decision","RESUME","reason","Synthetic access arranged"),200);op(s,"start",s.worker().token(),Map.of(),200);op(s,"exception",s.worker().token(),Map.of("type","MISSING_MATERIAL","reason","Seal × 1"),200);var report=call("GET","/api/v2/orders/"+s.order().path("id").asText(),admin,null,200).path("exceptionReport");assertEquals("MISSING_MATERIAL",report.path("type").asText());assertEquals("Seal × 1",report.path("note").asText());op(s,"exception/handle",admin,Map.of("decision","REASSIGN","reason","Synthetic alternate worker"),200);var w2=createUser(List.of(roleId("REPAIRER")),"REPAIRER");var start=java.time.OffsetDateTime.now().plusDays(1);call("PUT","/api/v2/workers/"+w2.id(),admin,Map.of("version",0,"skills",List.of(Map.of("itemId",s.item(),"level",3)),"availability",List.of(Map.of("startAt",start.toString(),"endAt",start.plusDays(7).toString()))),200);op(s,"assign",admin,Map.of("repairerId",Long.toString(w2.id())),200);call("GET","/api/v2/orders/"+s.order().path("id").asText(),s.worker().token(),null,404);var ns=new Scenario(s.student(),w2,s.order(),s.item(),s.building(),s.draft(),s.revision());appointment(ns,2);op(ns,"start",w2.token(),Map.of(),200);op(ns,"result",w2.token(),Map.of("description","Synthetic replaced"),200);op(ns,"acceptance",s.student().token(),Map.of("accepted",true),200);assertEquals(1,jdbc.queryForObject("select count(*) from v2_appointment where order_id=? and status='CANCELED'",Integer.class,Long.parseLong(s.order().path("id").asText())));}
 @Test void transactionalRollbackAfterRealEngineCommands()throws Exception{var s=scenario(false);assign(s);appointment(s,1);op(s,"start",s.worker().token(),Map.of(),200);long id=Long.parseLong(s.order().path("id").asText());long version=jdbc.queryForObject("select version from v2_order where order_id=?",Long.class,id);doThrow(new IllegalStateException("Injected audit failure")).when(auditTarget).record(any(),eq("CORE_RESULT_SUBMITTED"),anyString(),any(),anyMap());op(s,"result",s.worker().token(),Map.of("description","Synthetic rollback"),500);assertEquals(0,jdbc.queryForObject("select count(*) from repair_record where order_id=?",Integer.class,id));assertEquals(version,jdbc.queryForObject("select version from v2_order where order_id=?",Long.class,id));assertEquals("repairWork",engine.getTaskService().createTaskQuery().processInstanceBusinessKey("repair-order:"+id).singleResult().getTaskDefinitionKey());reset(auditTarget);op(s,"result",s.worker().token(),Map.of("description","Synthetic retry"),200);}
 @Test void scheduleConflictAndConcurrentDuplicateReview()throws Exception{var s=scenario(false);String path="/api/v2/orders/"+s.order().path("id").asText()+"/review";var pool=Executors.newFixedThreadPool(2);try{var a=pool.submit(()->raw("POST",path,admin,Map.of("version",0,"approved",true)).status());var b=pool.submit(()->raw("POST",path,admin,Map.of("version",0,"approved",true)).status());assertEquals(Set.of(200,409),Set.of(a.get(),b.get()));}finally{pool.shutdownNow();}op(s,"assign",admin,Map.of("repairerId",Long.toString(s.worker().id())),200);appointment(s,1);call("PUT","/api/v2/workers/"+s.worker().id(),admin,Map.of("version",0,"availability",List.of()),409);call("PUT","/api/v2/workers/me/availability",s.worker().token(),Map.of("version",0,"skills",List.of()),403);call("GET","/api/v2/orders?size=101",admin,null,400);call("GET","/api/v2/statistics",s.student().token(),null,403);}

 @Test void submissionRollbackAndConcurrentConversion()throws Exception{var s=scenario(false);var u=s.student();var d=call("POST","/api/v2/drafts",u.token(),Map.of("itemId",s.item(),"facilityId",jdbc.queryForObject("select facility_id::text from repair_draft_revision where id=?",String.class,Long.parseLong(s.revision())),"description","Synthetic second submission","contactName","Synthetic person","phone","00000000000"),200);String did=d.path("id").asText();String rev=call("GET","/api/v2/drafts/"+did,u.token(),null,200).path("revision").path("id").asText();long before=engine.getRuntimeService().createProcessInstanceQuery().count();int count=jdbc.queryForObject("select count(*) from repair_order",Integer.class);doThrow(new IllegalStateException("Injected post-process failure")).when(auditTarget).record(any(),eq("CORE_SUBMITTED"),anyString(),any(),anyMap());call("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev),500);assertEquals(before,engine.getRuntimeService().createProcessInstanceQuery().count());assertEquals(count,jdbc.queryForObject("select count(*) from repair_order",Integer.class));assertEquals("EDITABLE",jdbc.queryForObject("select state from repair_draft where id=?",String.class,Long.parseLong(did)));reset(auditTarget);var pool=Executors.newFixedThreadPool(2);try{var a=pool.submit(()->raw("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev)).status());var b=pool.submit(()->raw("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev)).status());assertEquals(Set.of(200,409),Set.of(a.get(),b.get()));}finally{pool.shutdownNow();}assertEquals(count+1,jdbc.queryForObject("select count(*) from repair_order",Integer.class));}
 @Test void scopedFormalImagesDoNotOpenDraftImages()throws Exception{var s=scenario(false);var image=upload(s.student().token(),fixture("png"),"synthetic.png",200);String facility=jdbc.queryForObject("select facility_id::text from repair_draft_revision where id=?",String.class,Long.parseLong(s.revision()));var d=call("POST","/api/v2/drafts",s.student().token(),Map.of("itemId",s.item(),"facilityId",facility,"description","Synthetic image report","contactName","Synthetic contact","phone","00000000000","imageIds",List.of(image.path("id").asText())),200);String did=d.path("id").asText();String rev=call("GET","/api/v2/drafts/"+did,s.student().token(),null,200).path("revision").path("id").asText();var o=call("POST","/api/v2/drafts/"+did+"/submit",s.student().token(),Map.of("version",1,"revisionId",rev),200);String id=o.path("id").asText();var refs=call("GET","/api/v2/orders/"+id+"/images",admin,null,200);assertEquals(1,refs.size());var other=student();String url=refs.get(0).path("contentUrl").asText();for(var pair:List.of(Map.entry(admin,200),Map.entry(s.student().token(),200),Map.entry(other.token(),404),Map.entry(s.worker().token(),404))){var response=HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+url)).header("Authorization","Bearer "+pair.getKey()).GET().build(),HttpResponse.BodyHandlers.ofByteArray());assertEquals(pair.getValue(),response.statusCode());if(response.statusCode()==200){assertEquals(24,javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(response.body())).getWidth());assertEquals("no-store",response.headers().firstValue("Cache-Control").orElseThrow());}}
 call("GET","/api/v2/images/"+image.path("id").asText(),admin,null,404);call("GET","/api/v2/drafts/"+did,admin,null,404);}
 @Test void submissionRevalidatesSourcesAndNeverAcceptsIncompleteData()throws Exception{var s=scenario(false);var u=s.student();var incomplete=call("POST","/api/v2/drafts",u.token(),Map.of("description","Synthetic incomplete"),200);String did=incomplete.path("id").asText();String rev=call("GET","/api/v2/drafts/"+did,u.token(),null,200).path("revision").path("id").asText();int before=jdbc.queryForObject("select count(*) from repair_order",Integer.class);call("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev),409);var asset=asset();String item=jdbc.queryForObject("select item_id::text from facility_type_repair_item where type_id=(select facility_type_id from facility where id=?)",String.class,Long.parseLong(asset.id()));var d=call("POST","/api/v2/drafts",u.token(),Map.of("itemId",item,"facilityId",asset.id(),"description","Synthetic fresh draft","contactName","Synthetic contact","phone","00000000000"),200);did=d.path("id").asText();rev=call("GET","/api/v2/drafts/"+did,u.token(),null,200).path("revision").path("id").asText();jdbc.update("update repair_item set enabled=false where id=?",Long.parseLong(item));call("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev),409);assertEquals(before,jdbc.queryForObject("select count(*) from repair_order",Integer.class));}
 @Test void confirmedBookingConflictAndRecommendationFiltering()throws Exception{var s=scenario(false);assign(s);var begin=java.time.OffsetDateTime.now().plusDays(2);op(s,"appointment",s.worker().token(),Map.of("startAt",begin.toString(),"endAt",begin.plusHours(1).toString()),200);String facility=jdbc.queryForObject("select facility_id::text from repair_draft_revision where id=?",String.class,Long.parseLong(s.revision()));var u=s.student();var d=call("POST","/api/v2/drafts",u.token(),Map.of("itemId",s.item(),"facilityId",facility,"description","Synthetic overlapping request","contactName","Synthetic contact","phone","00000000000","timeMode","WINDOW","windowStart",begin.toString(),"windowEnd",begin.plusMinutes(30).toString()),200);String rev=call("GET","/api/v2/drafts/"+d.path("id").asText(),u.token(),null,200).path("revision").path("id").asText();var o=call("POST","/api/v2/drafts/"+d.path("id").asText()+"/submit",u.token(),Map.of("version",1,"revisionId",rev),200);String id=o.path("id").asText();var r=call("GET","/api/v2/orders/"+id+"/recommendations",admin,null,200);assertEquals(0,r.path("candidates").size());assertEquals("TIME_CONFLICT",r.path("excluded").get(0).path("reason").asText());var second=new Scenario(u,s.worker(),o,s.item(),s.building(),d.path("id").asText(),rev);assign(second);op(second,"appointment",s.worker().token(),Map.of("startAt",begin.plusMinutes(10).toString(),"endAt",begin.plusHours(1).toString()),409);var other=createUser(List.of(roleId("REPAIRER")),"REPAIRER");call("POST","/api/v2/orders/"+id+"/start",other.token(),Map.of("version",2),404);}

 @Test void privateAddressSubmissionRequiresCurrentVerifiedResidency()throws Exception{
 var s=scenario(false);var u=s.student();var room=room("PRIVATE");var address=address(u,room.path("id").asText());var d=call("POST","/api/v2/drafts",u.token(),Map.of("itemId",s.item(),"addressId",address.path("id").asText(),"description","Synthetic private room report"),200);String did=d.path("id").asText();String rev=call("GET","/api/v2/drafts/"+did,u.token(),null,200).path("revision").path("id").asText();call("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev),409);var residency=grant(u,room.path("id").asText(),java.time.OffsetDateTime.now().minusDays(1).toString(),java.time.OffsetDateTime.now().plusDays(30).toString());call("PATCH","/api/v2/residencies/"+residency.path("id").asText(),admin,Map.of("version",0,"enabled",false),200);call("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev),409);call("PATCH","/api/v2/residencies/"+residency.path("id").asText(),admin,Map.of("version",1,"enabled",true),200);var official=call("POST","/api/v2/drafts/"+did+"/submit",u.token(),Map.of("version",1,"revisionId",rev),200);String id=official.path("id").asText();assertEquals(0,call("GET","/api/v2/orders/"+id+"/records",u.token(),null,200).path("total").asInt());assertEquals(0,call("GET","/api/v2/orders/"+id+"/appointments",u.token(),null,200).path("total").asInt());assertTrue(call("GET","/api/v2/system/info",admin,null,200).path("workflowEnabled").asBoolean());assertFalse(engine.getProcessEngineConfiguration().isAsyncExecutorActivate());assertFalse(engine.getProcessEngineConfiguration().isAsyncHistoryExecutorActivate());assertEquals("17",call("GET","/api/v2/system/info",admin,null,200).path("businessMigrationVersion").asText());
 }

 @Test void reportDateRangeAppliedBeforePaging()throws Exception{
   var s=scenario(false);
   long id=s.order().path("id").asLong();
   jdbc.update("update public.repair_order set created_at=timestamp '2026-01-31 23:59:59' where id=?",id);
   String day="?fromDate=2026-01-31&toDate=2026-01-31";
   for(String path:List.of("/api/v2/orders","/api/v2/workflow/tasks","/api/v2/statistics")){
     assertEquals(1,call("GET",path+day,admin,null,200).path("total").asInt());
     assertEquals(0,call("GET",path+"?fromDate=2026-02-01",admin,null,200).path("total").asInt());
     call("GET",path+"?fromDate=2026-02-01&toDate=2026-01-31",admin,null,400);
   }
 }

 @Test void messageIsolation()throws Exception{
   var s=scenario(false);
   String count="/api/v2/messages/count", news="/api/v2/announcements";
   var student=s.student().token();var worker=s.worker().token();
   assertEquals(1,call("GET",count,admin,null,200).path("events").asInt());
   assertEquals(0,call("GET",count,worker,null,200).path("events").asInt());
   assign(s);
   assertEquals(1,call("GET",count,worker,null,200).path("events").asInt());
   assertEquals(2,call("GET",count,student,null,200).path("events").asInt());
   var body=Map.of("title","Notice","body","Content","pinned",true);
   call("POST",news,student,body,403);
   call("GET","/api/v2/messages?kind=manage",worker,null,403);
   String id=call("POST",news,admin,body,200).path("id").asText();
   assertTrue(call("GET","/api/v2/messages?kind=notice",student,null,200).path("items").get(0).path("pinned").asBoolean());
   call("POST","/api/v2/messages/read",student,Map.of("kind","notice","id",id),200);
   assertEquals(0,call("GET",count,student,null,200).path("notices").asInt());
   assertEquals(1,call("GET",count,worker,null,200).path("notices").asInt());
   call("POST","/api/v2/messages/read",worker,Map.of("all",true),200);
   assertEquals(0,call("GET",count,worker,null,200).path("events").asInt());
   call("POST",news+"/"+id,admin,Map.of("action","withdraw"),200);
   assertEquals(0,call("GET",count,admin,null,200).path("notices").asInt());
 }

 @Test void miniProgramEndToEndWrites()throws Exception{
   var s=scenario(false);
   call("POST","/api/v2/parts",admin,Map.of("name","隔离测试密封圈"+newUsername(),"spec","标准","unit","个","typeIds",List.of()),200);
   var profileRole=createRole(Set.of("profile:read","profile:write","profile:password"));
   var roleIds=new ArrayList<String>(jdbc.queryForList("select role_id::text from public.sys_user_role where user_id=?",String.class,s.student().id()));roleIds.add(Long.toString(profileRole));
   call("PUT","/api/v2/users/"+s.student().id()+"/roles",admin,Map.of("version",userVersion(s.student().id()),"roleIds",roleIds),200);
   var refreshedStudent=login(s.student().username(),password);
   var ctx=Map.of("port",port,"student",refreshedStudent,"worker",s.worker().token(),"admin",admin,"order",s.order().path("id").asText(),"item",s.item(),"workerId",Long.toString(s.worker().id()));
   var pb=new ProcessBuilder("node",java.nio.file.Path.of("..","tests","mini-e2e.cjs").toAbsolutePath().toString());
   pb.environment().put("MINI_TEST_CONTEXT",json.writeValueAsString(ctx));pb.redirectErrorStream(true);
   var process=pb.start();String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertEquals(0,process.waitFor(),output);assertTrue(output.contains("MINI_E2E_PASS"),output);
 }
}
