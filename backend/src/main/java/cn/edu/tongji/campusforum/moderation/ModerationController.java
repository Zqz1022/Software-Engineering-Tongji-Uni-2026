package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.moderation.ModerationModels.*;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/moderation")
public class ModerationController {
    private final ModerationService moderation;
    public ModerationController(ModerationService moderation) { this.moderation=moderation; }
    @GetMapping("/reports")
    public Queue list(Principal principal, @RequestParam MultiValueMap<String,String> params) {
        return moderation.list(Long.parseLong(principal.getName()), Query.parse(params));
    }
    @GetMapping("/reports/{reportId}/evidence")
    public Evidence evidence(Principal principal, @PathVariable long reportId) {
        return moderation.evidence(Long.parseLong(principal.getName()), reportId);
    }
    @PostMapping("/reports/{reportId}/resolution")
    public Report resolve(Principal principal, @PathVariable long reportId, @RequestBody Resolution input) {
        return moderation.resolve(Long.parseLong(principal.getName()), reportId, input);
    }
    @PostMapping("/content-actions")
    @ResponseStatus(HttpStatus.CREATED)
    public AuditWriter.Audit content(Principal principal, @RequestBody ContentInput input) {
        return moderation.moderate(Long.parseLong(principal.getName()), input);
    }
}
