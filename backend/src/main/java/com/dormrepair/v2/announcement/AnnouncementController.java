package com.dormrepair.v2.announcement;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import com.dormrepair.v2.platform.api.V2Id;

@RestController
@RequestMapping("/api/v2/announcements")
@ConditionalOnProperty(name="app.v2.core.enabled", havingValue="true")
public class AnnouncementController {
 private final AnnouncementService service;
 public AnnouncementController(AnnouncementService service) { this.service=service; }
 @GetMapping Object feed(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="") String keyword) {return service.list(false,page,size,keyword,"");}
 @GetMapping("/admin") Object admin(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="") String status) {return service.list(true,page,size,keyword,status);}
 @GetMapping("/locations") Object locations(){return service.locations();}
 @GetMapping("/{id}") Object detail(@PathVariable String id){return service.detail(V2Id.parse(id).value());}
 @PostMapping Object create(@RequestBody Map<String,Object> body){return service.save(null,body);}
 @PutMapping("/{id}") Object edit(@PathVariable String id,@RequestBody Map<String,Object> body){return service.save(V2Id.parse(id).value(),body);}
 @PostMapping("/{id}/{action:publish|withdraw|pin}") Object action(@PathVariable String id,@PathVariable String action,@RequestBody Map<String,Object> body){return service.action(V2Id.parse(id).value(),action,body);}
}
