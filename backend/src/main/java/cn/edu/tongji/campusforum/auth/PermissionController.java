package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.PermissionSet;
import java.security.Principal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PermissionController {
    private final AccountPolicy accounts;
    public PermissionController(AccountPolicy accounts) { this.accounts = accounts; }
    @GetMapping("/api/v1/auth/permissions")
    public PermissionSet get(Principal principal) {
        return accounts.permissions(Long.parseLong(principal.getName()));
    }
}
