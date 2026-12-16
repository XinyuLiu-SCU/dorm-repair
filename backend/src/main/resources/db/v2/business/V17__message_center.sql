create table public.v2_announcement(
 id bigint generated always as identity primary key,
 title varchar(80) not null, body varchar(3000) not null,
 author_id bigint not null references public.sys_user(id),
 pinned boolean not null default false, published_at timestamptz not null default now(),
 expires_at timestamptz, withdrawn boolean not null default false
);
create table public.v2_message_read(
 user_id bigint not null references public.sys_user(id) on delete cascade,
 kind text not null, message_id bigint not null, primary key(user_id,kind,message_id)
);
create table public.v2_message_launch(started_at timestamptz not null default now());
insert into public.v2_message_launch default values;
create index v2_notice_assignment on public.v2_order_event(order_id,id desc) where action='ASSIGNED';
create view public.v2_message_feed as
 select 'notice'::text kind,id,title,body,published_at as sent_at,expires_at,pinned,
 null::bigint order_id,null::bigint recipient,'all' as audience,false as historical
 from public.v2_announcement where not withdrawn and (expires_at is null or expires_at>now())
 union all
 select 'event',e.id,
 case e.action
 when 'SUBMITTED' then case when e.details->>'needsClassification'='true' or v.snapshot#>>'{itemSnapshot,needsClassification}'='true' then '新报修待归类' else '收到新报修' end
 when 'REVIEWED' then case when e.details->>'approved'='true' then '报修审核通过' else '报修已驳回' end
 when 'ASSIGNED' then case when dest.role='worker' then '收到新派单' else '已分配维修师傅' end
 when 'APPOINTMENT_AUTO_SCHEDULED' then '上门时间已安排'
 when 'APPOINTMENT_NOTIFIED' then '上门时间已调整'
 when 'APPOINTMENT_PROPOSED' then '请确认上门时间'
 when 'APPOINTMENT_REMINDER' then '上门时间待确认'
 when 'APPOINTMENT_DECIDED' then case when e.details->>'accepted'='true' then '学生已确认上门时间' else '请重新安排上门时间' end
 when 'APPOINTMENT_EXPIRED' then '改期提议已过期'
 when 'EXCEPTION_REPORTED' then case when e.details->>'type'='MISSING_MATERIAL' then '维修等待备料' else '维修异常待协调' end
 when 'EXCEPTION_HANDLED' then case when e.details->>'decision'='RESUME' then '可恢复维修' else '正在重新派单' end
 when 'RESULT_SUBMITTED' then '维修完成，请验收'
 when 'REWORK_REQUESTED' then '学生申请返修'
 when 'ACCEPTED' then '学生已验收'
 end,
 concat('工单 #',o.id,' · ',o.title),e.created_at,null,false,o.id,
 case dest.role when 'student' then o.student_id when 'worker' then o.repairer_id end,
 dest.role,e.created_at < (select started_at from public.v2_message_launch)
 from public.v2_order_event e join public.repair_order o on o.id=e.order_id
 join public.v2_order v on v.order_id=o.id
 cross join lateral (values
 ('admin',e.action in ('SUBMITTED','EXCEPTION_REPORTED')),
 ('student',e.action in ('REVIEWED','ASSIGNED','APPOINTMENT_AUTO_SCHEDULED','APPOINTMENT_NOTIFIED','APPOINTMENT_PROPOSED','APPOINTMENT_REMINDER','EXCEPTION_REPORTED','EXCEPTION_HANDLED','RESULT_SUBMITTED')),
 ('worker',e.action in ('ASSIGNED','APPOINTMENT_DECIDED','APPOINTMENT_EXPIRED','REWORK_REQUESTED','ACCEPTED') or (e.action='EXCEPTION_HANDLED' and e.details->>'decision'='RESUME'))
 ) dest(role,visible)
 where dest.visible and (dest.role<>'worker' or o.repairer_id::text=(
 select a.details->>'repairerId' from public.v2_order_event a where a.order_id=o.id and a.action='ASSIGNED' and a.id<=e.id order by a.id desc limit 1
 ));
