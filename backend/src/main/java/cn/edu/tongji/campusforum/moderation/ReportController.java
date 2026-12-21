package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.chat.api.ChatEvidence;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {
    private final ReportService reports;
    public ReportController(ReportService reports) { this.reports = reports; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Report create(Principal principal, @RequestBody ReportInput input) {
        return reports.create(Long.parseLong(principal.getName()), input);
    }

    @GetMapping
    public Report.Page list(Principal principal, @RequestParam MultiValueMap<String, String> params) {
        return reports.list(Long.parseLong(principal.getName()), ReportQuery.parse(params));
    }

    @GetMapping("/{reportId}")
    public Report get(Principal principal, @PathVariable long reportId) {
        return reports.get(Long.parseLong(principal.getName()), reportId);
    }

    @GetMapping("/{reportId}/messages")
    public ChatEvidence.MessageEvidence messages(Principal principal, @PathVariable long reportId) {
        return reports.messages(Long.parseLong(principal.getName()), reportId);
    }
    @PostMapping("/{reportId}/withdrawal")
    public Report withdraw(Principal principal, @PathVariable long reportId) {
        return reports.withdraw(Long.parseLong(principal.getName()), reportId);
    }

    @DeleteMapping("/{reportId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Principal principal, @PathVariable long reportId) {
        reports.delete(Long.parseLong(principal.getName()), reportId);
    }

}
