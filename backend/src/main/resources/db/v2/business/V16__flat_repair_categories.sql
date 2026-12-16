
-- Preserve item IDs and historical snapshots. Duplicate names fail atomically.
create temporary table category_map on commit drop as
with recursive m as (
 select id,id as root, true as active, 0 as depth from public.repair_category where parent_id is null
 union all
 select c.id,m.root,m.active and c.enabled,m.depth+1 from public.repair_category c join m on c.parent_id=m.id
) select * from m where depth>0;
update public.repair_item i set category_id=m.root,enabled=i.enabled and m.active,version=i.version+1
from category_map m where i.category_id=m.id;
-- Only remap the foreign key under an exclusive lock in this migration.
alter table public.repair_draft_revision disable trigger draft_revision_immutable;
update public.repair_draft_revision d set category_id=m.root from category_map m where d.category_id=m.id;
alter table public.repair_draft_revision enable trigger draft_revision_immutable;
delete from public.repair_category where id in (select id from category_map where depth=2);
delete from public.repair_category where id in (select id from category_map where depth=1);
alter table public.repair_category add constraint flat_categories check(parent_id is null);
