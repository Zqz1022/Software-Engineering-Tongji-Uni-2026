package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.moderation.ModerationModels.*;
import java.security.Principal;
import cn.edu.tongji.campusforum.forum.api.ForumModeration.*;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/moderation")
public class ModerationController {
    private final ModerationService moderation;
    public ModerationController(ModerationService moderation) { this.moderation=moderation; }
    @GetMapping("/content-actions")
    public ActivityPage activities(Principal principal, @RequestParam MultiValueMap<String,String> params) {
        return moderation.activities(Long.parseLong(principal.getName()), ActivityQuery.parse(params));
    }
    @GetMapping("/contents/{targetType}/{targetId}")
    public ContentDetail inspect(Principal principal, @PathVariable ContentType targetType, @PathVariable long targetId) {
        return moderation.inspect(Long.parseLong(principal.getName()), new ContentRef(targetType,targetId));
    }
    @GetMapping("/reports")
    public Queue list(Principal principal, @RequestParam MultiValueMap<String,String> params) {
        return moderation.list(Long.parseLong(principal.getName()), Query.parse(params));
    }
    @GetMapping("/reports/{targetType}/{targetId}/evidence")
    public Evidence evidence(Principal principal, @PathVariable ContentType targetType, @PathVariable long targetId) {
        return moderation.evidence(Long.parseLong(principal.getName()), new ContentRef(targetType,targetId));
    }
    @PostMapping("/reports/{targetType}/{targetId}/resolution")
    public Evidence resolve(Principal principal, @PathVariable ContentType targetType, @PathVariable long targetId, @RequestBody Resolution input) {
        return moderation.resolve(Long.parseLong(principal.getName()), new ContentRef(targetType,targetId), input);
    }
    @PostMapping("/content-actions")
    @ResponseStatus(HttpStatus.CREATED)
    public AuditWriter.Audit content(Principal principal, @RequestBody ContentInput input) {
        return moderation.moderate(Long.parseLong(principal.getName()), input);
    }
}
