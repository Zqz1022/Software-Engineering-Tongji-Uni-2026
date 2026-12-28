package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations.*;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/membership")
public class MembershipAdminController {
    private final AdminService admin;
    public MembershipAdminController(AdminService admin) { this.admin = admin; }
    private long actor(Principal principal) { return Long.parseLong(principal.getName()); }
    private void noQuery(MultiValueMap<String, String> query) {
        if (!query.isEmpty()) throw AdminQuery.invalid();
    }
    @GetMapping("/plans")
    public PlanList plans(Principal principal, @RequestParam MultiValueMap<String, String> query) {
        noQuery(query); return admin.plans(actor(principal));
    }
    @PostMapping("/plans") @ResponseStatus(HttpStatus.CREATED)
    public Plan create(Principal principal, @RequestBody PlanInput input, @RequestParam MultiValueMap<String, String> query) {
        noQuery(query); return admin.createPlan(actor(principal), input);
    }
    @PutMapping("/plans/{planId}")
    public Plan update(Principal principal, @PathVariable long planId, @RequestBody PlanInput input,
            @RequestParam MultiValueMap<String, String> query) {
        noQuery(query); return admin.updatePlan(actor(principal), planId, input);
    }
    @DeleteMapping("/plans/{planId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Principal principal, @PathVariable long planId, @RequestBody PlanDelete input,
            @RequestParam MultiValueMap<String, String> query) {
        noQuery(query); admin.deletePlan(actor(principal), planId, input);
    }
    @GetMapping("/orders")
    public OrderPage orders(Principal principal, @RequestParam MultiValueMap<String, String> query) {
        return admin.orders(actor(principal), OrderQuery.parse(query));
    }
}
