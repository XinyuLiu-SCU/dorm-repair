package com.dormrepair.v2.core;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import com.dormrepair.v2.identity.SecurityAudit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2/parts")
@ConditionalOnProperty(name="app.v2.core.enabled",havingValue="true")
public class PartController {
    private final CoreService core;

    private final JdbcTemplate db;
    private final SecurityAudit audit;

    public PartController(CoreService core, JdbcTemplate db, SecurityAudit audit) {
        this.db = db;
        this.audit = audit;
        this.core = core;
    }

    @GetMapping
    @Transactional(readOnly=true)
    public Object catalog() {
        var user = core.actor();
        boolean admin = core.admin(user);
        if (!admin && !user.permissions().contains("legacy:repairer")) throw CoreService.fail(403);
        var types = db.queryForList("select id::text,name,enabled from public.facility_type order by sort_order,id");
        var parts = db.queryForList("""
            with latest_exception as (
                select distinct on (e.order_id) e.details
                from public.v2_order_event e
                join public.v2_order o on o.order_id=e.order_id
                where o.stage='EXCEPTION' and e.action in ('EXCEPTION_REPORTED','MATERIAL_SUPPLEMENTED')
                order by e.order_id,e.id desc
            ), materials as (
                select m as item, false as pending
                from public.v2_order_event e
                cross join lateral jsonb_array_elements(e.details->'materials') m
                where e.action='RESULT_SUBMITTED'
                union all
                select details->'material', true from latest_exception
                where details->>'type'='MISSING_MATERIAL'
            ), totals as (
                select item->>'partId' as part_id, item->>'unit' as unit,
                       sum((item->>'quantity')::numeric) filter(where pending) as needed,
                       sum((item->>'quantity')::numeric) filter(where not pending) as used
                from materials where item->>'partId' is not null and item->>'unit' is not null
                group by item->>'partId',item->>'unit'
            )
            select p.*,
                coalesce((select jsonb_agg(t.type_id::text order by t.type_id)
                          from public.facility_type_part t where t.part_id=p.id),'[]') as type_ids,
                coalesce(jsonb_object_agg(q.unit,q.used) filter(where q.used>0),'{}') as used_totals,
                coalesce(jsonb_object_agg(q.unit,q.needed) filter(where q.needed>0),'{}') as pending_totals
            from public.repair_part p left join totals q on q.part_id=p.id::text
            where p.enabled or ? group by p.id order by p.enabled desc,p.id
            """,admin);
        return Map.of("types",types,"parts",parts.stream().map(core::view).toList());
    }

    @PostMapping
    @Transactional
    public Object save(@RequestBody Map<String,Object> body) {
        core.lock();
        var user = core.actor();
        if (!core.admin(user)) throw CoreService.fail(403);
        core.keys(body,"id","version","name","spec","unit","enabled","typeIds");
        String name = core.text(body.get("name"),60);
        String spec = "".equals(body.get("spec")) ? "" : core.optional(body,"spec",80);
        String unit = core.text(body.get("unit"),10);
        boolean enabled = core.bool(body.getOrDefault("enabled",true));
        if (!(body.get("typeIds") instanceof List<?> types)) throw CoreService.fail(400);
        var ids = types.stream().map(core::id).distinct().toList();
        Long id = body.containsKey("id") ? core.id(body.get("id")) : null;
        if (db.queryForObject("select exists(select 1 from public.repair_part where name=? and spec=? and id<>?)",
                Boolean.class,name,spec,id==null ? 0L : id)) throw CoreService.fail(409);
        if (id==null) {
            id=db.queryForObject("insert into public.repair_part(name,spec,unit,enabled) values(?,?,?,?) returning id",
                Long.class,name,spec,unit,enabled);
        } else {
            int version=core.integer(body.get("version"),0,Integer.MAX_VALUE);
            if (db.update("update public.repair_part set name=?,spec=?,unit=?,enabled=?,version=version+1 where id=? and version=?",
                name,spec,unit,enabled,id,version)!=1) throw CoreService.fail(409);
            db.update("delete from public.facility_type_part where part_id=?",id);
        }
        for (long type : ids) {
            if (db.update("insert into public.facility_type_part(type_id,part_id) select id,? from public.facility_type where id=?",id,type)!=1)
                throw CoreService.fail(400);
        }
        audit.record(user.user().id(),"PART_SAVED","REPAIR_PART",id,Map.of("enabled",enabled));
        return Map.of("id",id.toString());
    }
}
