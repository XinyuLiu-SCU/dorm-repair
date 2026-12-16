package com.dormrepair.v2.core;

import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2")
@ConditionalOnProperty(name="app.v2.core.enabled",havingValue="true")
public class NewsController {
 private final CoreService core;
 private final org.springframework.jdbc.core.JdbcTemplate db;
 private final com.dormrepair.v2.identity.RbacIdentity security;
 public NewsController(CoreService core,org.springframework.jdbc.core.JdbcTemplate db,com.dormrepair.v2.identity.RbacIdentity security){
   this.core=core;this.db=db;this.security=security;
 }

 private String feed(){
   var a=core.actor();
   var roles=new ArrayList<String>();
   roles.add("audience='all'");
   if(core.admin(a)) roles.add("audience='admin'");
   for(String role:List.of("student","worker")){
     if(a.permissions().contains(role.equals("student")?"draft:own":"legacy:repairer"))
       roles.add("(audience='"+role+"' and recipient="+a.user().id()+")");
   }
   return "select distinct m.kind,m.id,m.title,m.body,m.sent_at,m.expires_at,m.pinned,m.order_id,"+
     "(not historical and r.user_id is null) as unread from public.v2_message_feed m "+
     "left join public.v2_message_read r on r.kind=m.kind and r.message_id=m.id and r.user_id="+a.user().id()+
     " where "+String.join(" or ",roles);
 }
 @GetMapping("/messages/count")
 public Object counts(){
   return db.queryForMap("select count(*) filter(where kind='event') events,count(*) filter(where kind='notice') notices from ("+feed()+") f where unread");
 }
 @GetMapping("/messages")
 public Object list(@RequestParam String kind,@RequestParam(defaultValue="0") int page){
   if(!Set.of("event","notice","manage").contains(kind)||page<0||page>1000000)throw CoreService.fail(400);
   String sql;
   if(kind.equals("manage")){
     security.require("legacy:admin");
     sql="select id,title,body,pinned,published_at sent_at,expires_at,withdrawn,expires_at<=now() expired from public.v2_announcement";
   }else sql="select * from ("+feed()+") f where kind='"+kind+"'";
   var rows=db.queryForList(sql+" order by pinned desc,sent_at desc,id desc limit 16 offset ?",page*15);
   return Map.of("items",rows.stream().limit(15).map(core::view).toList(),"more",rows.size()>15);
 }
 @PostMapping("/messages/read")
 @Transactional public Object read(@RequestBody Map<String,Object> b){
   core.keys(b,"kind","id","all");
   boolean all=Boolean.TRUE.equals(b.get("all"));
   if(!all&&!Set.of("event","notice").contains(core.text(b.get("kind"),8)))throw CoreService.fail(400);
   Object[] args=all?new Object[]{}:new Object[]{b.get("kind"),core.id(b.get("id"))};
   db.update("insert into public.v2_message_read(user_id,kind,message_id) select "+core.actor().user().id()+
     ",kind,id from ("+feed()+") f where unread"+(all?"":" and kind=? and id=?")+" on conflict do nothing",args);
   return counts();
 }
 @PostMapping("/announcements")
 @Transactional public Object publish(@RequestBody Map<String,Object> b){
   var user=security.require("legacy:admin").user().id();
   core.keys(b,"title","body","pinned","expiresAt");
   OffsetDateTime expiry=null;
   if(b.get("expiresAt")!=null){
     try{expiry=OffsetDateTime.parse(core.text(b.get("expiresAt"),50));}
     catch(DateTimeException e){throw CoreService.fail(400);}
     if(!expiry.isAfter(OffsetDateTime.now()))throw CoreService.fail(400);
   }
   var id=db.queryForObject("insert into public.v2_announcement(title,body,pinned,expires_at,author_id) values(?,?,?,?,?) returning id",
     Long.class,core.text(b.get("title"),80),core.text(b.get("body"),3000),core.bool(b.getOrDefault("pinned",false)),expiry,user);
   return Map.of("id",id.toString());
 }
 @PostMapping("/announcements/{id}")
 @Transactional public Object change(@PathVariable String id,@RequestBody Map<String,Object> b){
   security.require("legacy:admin");
   core.keys(b,"action");
   String change=switch(core.text(b.get("action"),12)){
     case "pin" -> "pinned=true";
     case "unpin" -> "pinned=false";
     case "withdraw" -> "withdrawn=true,pinned=false";
     default -> throw CoreService.fail(400);
   };
   if(db.update("update public.v2_announcement set "+change+" where id=? and not withdrawn",core.id(id))!=1)throw CoreService.fail(409);
   return Map.of("ok",true);
 }
}
