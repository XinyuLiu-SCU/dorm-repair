alter table public.v2_appointment
    add column confirm_by timestamptz,
    add column decided_at timestamptz,
    add column reminded_at timestamptz,
    add column decision_reason varchar(500) not null default '',
    add column notification_only boolean not null default false,
    add column supersedes_id bigint references public.v2_appointment(id);

update public.v2_appointment set confirm_by=start_at where status='PROPOSED';

alter table public.v2_appointment drop constraint v2_appointment_status_check;
alter table public.v2_appointment add constraint v2_appointment_status_check
    check (status in ('PROPOSED','CONFIRMED','DECLINED','CANCELED','EXPIRED'));
create index ix_v2_appointment_confirm_by on public.v2_appointment(confirm_by) where status='PROPOSED';

alter table public.v2_order_event alter column actor_id drop not null;
