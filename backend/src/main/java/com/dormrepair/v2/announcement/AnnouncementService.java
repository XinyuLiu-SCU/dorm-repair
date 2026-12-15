package com.dormrepair.v2.announcement;

import java.util.*;
import java.time.OffsetDateTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.dormrepair.v2.identity.*;
import com.dormrepair.v2.platform.api.*;

@Service
@ConditionalOnProperty(name="app.v2.core.enabled",havingValue="true")
public class AnnouncementService {
 private final JdbcTemplate db; private final RbacIdentity identity; private final SecurityAudit audit;
 public AnnouncementService(JdbcTemplate db,RbacIdentity identity,SecurityAudit audit){this.db=db;this.identity=identity;this.audit=audit;}
 private static ResponseStatusException fail(int code,String message){return new ResponseStatusException(HttpStatus.valueOf(code),message);}
 private static final String SELECT="select a.*,c.name campus_name,b.name building_name from public.v2_announcement a left join public.campus c on c.id=a.campus_id left join public.building b on b.id=a.building_id ";
 private static final String LIVE="a.status='PUBLISHED' and (a.expires_at is null or a.expires_at>current_timestamp)";
 private String scope(RbacIdentity.Identity actor){
  if(actor.permissions().contains("announcement:manage"))return "true";
  long user=actor.user().id();
  // Students receive notices for current confirmed residences. Workers receive notices for their base building.
  return "(a.scope='ALL' or exists(select 1 from public.room_resident rr join public.room r on r.id=rr.room_id join public.building_floor f on f.id=r.floor_id join public.building b on b.id=f.building_id where rr.user_id="+user+" and rr.enabled and rr.valid_from<=current_timestamp and (rr.valid_to is null or rr.valid_to>current_timestamp) and ((a.scope='CAMPUS' and a.campus_id=b.campus_id) or (a.scope='BUILDING' and a.building_id=b.id))) or exists(select 1 from public.v2_worker w join public.building b on b.id=w.base_building_id where w.user_id="+user+" and ((a.scope='CAMPUS' and a.campus_id=b.campus_id) or (a.scope='BUILDING' and a.building_id=b.id))))";
 }
 private Map<String,Object> map(ResultSet rs,int n)throws SQLException{
  var m=new LinkedHashMap<String,Object>();
  for(String key:List.of("id","campus_id","building_id")){Object v=rs.getObject(key);m.put(switch(key){case "campus_id"->"campusId";case "building_id"->"buildingId";default->key;},v==null?null:v.toString());}
  for(String key:List.of("title","content","category","scope","status"))m.put(key,rs.getString(key));
  m.put("campusName",rs.getString("campus_name"));m.put("buildingName",rs.getString("building_name"));m.put("publisherName",rs.getString("publisher_name"));
  for(String key:List.of("created_at","published_at","expires_at")){var value=rs.getObject(key,OffsetDateTime.class);m.put(switch(key){case "created_at"->"createdAt";case "published_at"->"publishedAt";default->"expiresAt";},value==null?null:value.toString());}
  var expires=rs.getObject("expires_at",OffsetDateTime.class);
  m.put("effectiveStatus","PUBLISHED".equals(rs.getString("status"))&&expires!=null&&!expires.isAfter(OffsetDateTime.now())?"EXPIRED":rs.getString("status"));
  m.put("pinned",rs.getBoolean("pinned"));m.put("version",rs.getInt("version"));return m;
 }
 @Transactional(readOnly=true) public Object list(boolean manage,int page,int size,String keyword,String status){
  var actor=identity.require(manage?"announcement:manage":"announcement:read");var request=new V2Page.Request(page,size);
  if(keyword.length()>120)throw fail(400,"关键词过长");
  String where=manage?"true":"("+LIVE+") and "+scope(actor);var args=new ArrayList<Object>();
  if(!keyword.isBlank()){where+=" and position(lower(?) in lower(a.title))>0";args.add(keyword.trim());}
  if(manage&&!status.isBlank()){
   if(!Set.of("DRAFT","PUBLISHED","WITHDRAWN","EXPIRED").contains(status))throw fail(400,"公告状态无效");
   if(status.equals("EXPIRED"))where+=" and a.status='PUBLISHED' and a.expires_at<=current_timestamp";
   else if(status.equals("PUBLISHED"))where+=" and "+LIVE;
   else {where+=" and a.status=?";args.add(status);}
  }
  long total=db.queryForObject("select count(*) from public.v2_announcement a where "+where,Long.class,args.toArray());
  args.add(size);args.add(request.offset());
  return new V2Page<>(db.query(SELECT+" where "+where+" order by a.pinned desc,a.published_at desc nulls last,a.id desc limit ? offset ?",this::map,args.toArray()),page,size,total);
 }
 @Transactional(readOnly=true) public Object detail(long id){
  var actor=identity.require("announcement:read");String where=actor.permissions().contains("announcement:manage")?"true":"("+LIVE+") and "+scope(actor);
  return db.query(SELECT+"where a.id=? and "+where,this::map,id).stream().findFirst().orElseThrow(()->fail(404,"公告不存在或不在可见范围"));
 }
 @Transactional(readOnly=true) public Object locations(){identity.require("announcement:manage");return Map.of("campuses",db.queryForList("select id::text id,name from public.campus where enabled order by id"),"buildings",db.queryForList("select id::text id,campus_id::text as \"campusId\",name from public.building where enabled order by id"));}
 private String text(Map<String,Object>b,String key,int max){if(!(b.get(key) instanceof String s)||s.isBlank()||s.length()>max)throw fail(400,"请正确填写"+key);return s.trim();}
 private long version(Map<String,Object>b){Object v=b.get("version");if(!(v instanceof Number n)||n.longValue()<0||n.doubleValue()!=n.longValue())throw fail(400,"缺少有效版本号");return n.longValue();}
 private void keys(Map<String,Object>b,String...allowed){if(!Set.of(allowed).containsAll(b.keySet()))throw fail(400,"包含不支持的字段");}
 private Map<String,Object> lock(long id,Map<String,Object>b){var rows=db.queryForList("select * from public.v2_announcement where id=? for update",id);if(rows.isEmpty())throw fail(404,"公告不存在");var row=rows.getFirst();if(((Number)row.get("version")).longValue()!=version(b))throw fail(409,"公告已更新，请刷新后重试");return row;}
 @Transactional public Object save(Long id,Map<String,Object>b){
  var actor=identity.require("announcement:manage");keys(b,"version","title","content","category","scope","campusId","buildingId","pinned","expiresAt");
  if(id!=null&&"PUBLISHED".equals(lock(id,b).get("status")))throw fail(409,"请先撤下已发布公告再编辑");
  String title=text(b,"title",120),content=text(b,"content",10000),category=text(b,"category",20),scope=text(b,"scope",10);
  if(!Set.of("MAINTENANCE","UTILITY","SERVICE","GUIDE").contains(category)||!Set.of("ALL","CAMPUS","BUILDING").contains(scope))throw fail(400,"无效公告类型或范围");
  Long campus=null,building=null;
  if(!scope.equals("ALL")){campus=V2Id.parse(text(b,"campusId",30)).value();if(db.queryForObject("select count(*) from public.campus where id=? and enabled",Integer.class,campus)!=1)throw fail(400,"校区不可用");}
  if(scope.equals("BUILDING")){building=V2Id.parse(text(b,"buildingId",30)).value();if(db.queryForObject("select count(*) from public.building where id=? and campus_id=? and enabled",Integer.class,building,campus)!=1)throw fail(400,"楼栋与校区不匹配");}
  if(!(b.getOrDefault("pinned",false) instanceof Boolean))throw fail(400,"置顶值无效");
  OffsetDateTime expires=null;if(b.get("expiresAt")!=null){try{expires=OffsetDateTime.parse(b.get("expiresAt").toString());}catch(Exception ex){throw fail(400,"失效时间格式无效");}if(!expires.isAfter(OffsetDateTime.now()))throw fail(400,"失效时间须晚于当前时间");}
  if(id==null)id=db.queryForObject("insert into public.v2_announcement(title,content,category,scope,campus_id,building_id,pinned,expires_at,created_by) values (?,?,?,?,?,?,?,?,?) returning id",Long.class,title,content,category,scope,campus,building,b.getOrDefault("pinned",false),expires,actor.user().id());
  else db.update("update public.v2_announcement set title=?,content=?,category=?,scope=?,campus_id=?,building_id=?,pinned=?,expires_at=?,version=version+1,updated_at=current_timestamp where id=?",title,content,category,scope,campus,building,b.getOrDefault("pinned",false),expires,id);
  audit.record(actor.user().id(),"ANNOUNCEMENT_SAVED","ANNOUNCEMENT",id,Map.of());return detail(id);
 }
 @Transactional public Object action(long id,String action,Map<String,Object>b){
  var actor=identity.require("announcement:manage");if(action.equals("pin"))keys(b,"version","pinned");else keys(b,"version");var row=lock(id,b);String state=row.get("status").toString();
  if(action.equals("pin")){if(!(b.get("pinned") instanceof Boolean))throw fail(400,"置顶值无效");db.update("update public.v2_announcement set pinned=?,version=version+1,updated_at=current_timestamp where id=?",b.get("pinned"),id);}
  else if(action.equals("publish")){
   if(state.equals("PUBLISHED"))throw fail(409,"公告已经发布");
   Object expires=row.get("expires_at");if(expires!=null&&!db.queryForObject("select expires_at>current_timestamp from public.v2_announcement where id=?",Boolean.class,id))throw fail(409,"请先修改失效时间");
   db.update("update public.v2_announcement set status='PUBLISHED',published_at=current_timestamp,publisher_name=?,version=version+1,updated_at=current_timestamp where id=?",actor.user().realName(),id);
  }else{if(!state.equals("PUBLISHED"))throw fail(409,"只能撤下已发布公告");db.update("update public.v2_announcement set status='WITHDRAWN',version=version+1,updated_at=current_timestamp where id=?",id);}
  audit.record(actor.user().id(),"ANNOUNCEMENT_"+action.toUpperCase(Locale.ROOT),"ANNOUNCEMENT",id,Map.of());return detail(id);
 }
}
