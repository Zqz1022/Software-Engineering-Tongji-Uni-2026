package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.moderation.PrivateReportService.*;
import java.security.Principal;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class PrivateReportController {
    private final PrivateReportService reports;
    public PrivateReportController(PrivateReportService reports) { this.reports=reports; }
    private long actor(Principal p) { return Long.parseLong(p.getName()); }
    @GetMapping("/admin/message-reports") public Page list(Principal p,@RequestParam MultiValueMap<String,String> q) { return reports.list(actor(p),AdminQuery.parse(q,Set.of("status","assignment"))); }
    @GetMapping("/moderation/reports/{id}/evidence") public Evidence evidence(Principal p,@PathVariable long id) { return reports.evidence(actor(p),id); }
    @PutMapping("/moderation/reports/{id}/assignment") public Summary assign(Principal p,@PathVariable long id,@RequestBody Assignment input) { return reports.assign(actor(p),id,input); }
    @PostMapping("/moderation/reports/{id}/resolution") public Evidence resolve(Principal p,@PathVariable long id,@RequestBody Resolution input) { return reports.resolve(actor(p),id,input); }
}
