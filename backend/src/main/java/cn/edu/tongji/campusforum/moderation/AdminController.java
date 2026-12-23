package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.forum.api.BoardAdministration.*;
import cn.edu.tongji.campusforum.user.api.AccountAdministration.*;
import cn.edu.tongji.campusforum.membership.api.MembershipAdministration.ExpiryUpdate;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import java.security.Principal;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final AdminService admin;
    public AdminController(AdminService admin) { this.admin=admin; }
    private long actor(Principal p) { return Long.parseLong(p.getName()); }
    @GetMapping("/users") public AdminService.ManagedUserPage users(Principal p,@RequestParam MultiValueMap<String,String> q) { return admin.users(actor(p),AdminQuery.parse(q,Set.of("keyword"))); }
    @PutMapping("/users/{id}/restriction") public AdminService.ManagedUser restriction(Principal p,@PathVariable long id,@RequestBody RestrictionUpdate input) { return admin.restriction(actor(p),id,input); }
    @PutMapping("/users/{id}/roles") public AdminService.ManagedUser roles(Principal p,@PathVariable long id,@RequestBody RoleUpdate input) { return admin.roles(actor(p),id,input); }
    @PutMapping("/users/{id}/membership") public MembershipView membership(Principal p,@PathVariable long id,@RequestBody ExpiryUpdate input) { return admin.membership(actor(p),id,input); }
    @GetMapping("/boards") public BoardList boards(Principal p) { return admin.boards(actor(p)); }
    @PostMapping("/boards") @ResponseStatus(HttpStatus.CREATED) public BoardAdmin create(Principal p,@RequestBody BoardCreate input) { return admin.createBoard(actor(p),input); }
    @PutMapping("/boards/{id}") public BoardAdmin update(Principal p,@PathVariable long id,@RequestBody BoardUpdate input) { return admin.updateBoard(actor(p),id,input); }
    @DeleteMapping("/boards/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(Principal p,@PathVariable long id,@RequestBody BoardDelete input) { admin.deleteBoard(actor(p),id,input); }
    @GetMapping("/audit-events") public AdminService.AuditPage audit(Principal p,@RequestParam MultiValueMap<String,String> q) { return admin.audit(actor(p),AdminQuery.parse(q,Set.of("actorRole","actorName","targetType","reportRelated"))); }
}
