package cn.edu.tongji.campusforum.user.api;

import cn.edu.tongji.campusforum.common.ActionReason;
import cn.edu.tongji.campusforum.common.AdminQuery;
import java.util.List;
import java.util.HashSet;

public interface AccountAdministration {
    void lockAdministration();
    AdminUser get(long id);
    UserPage list(long actorId, AdminQuery query);
    AdminUser setRestriction(long actorId,long targetId,boolean restricted);
    AdminUser replaceRoles(long actorId,long targetId,RoleUpdate input);
    void removeBoardScope(long actorId,long boardId);
    void initialize(long userId);
    record AdminUser(long id,String displayName,String status,PermissionSet permissions) {}
    record UserPage(List<AdminUser> items,long page,int size,long total,long activeAdministratorCount) {}
    record RestrictionUpdate(Boolean restricted,String reason) {
        public void validate() { if(restricted==null) throw AdminQuery.invalid(); ActionReason.validate(reason); }
    }
    record RoleUpdate(Boolean administrator,List<Long> moderatedBoardIds,String reason) {
        public void validate() {
            ActionReason.validate(reason);
            if(administrator==null || moderatedBoardIds==null || moderatedBoardIds.stream().anyMatch(id -> id==null || id<1 || id>9007199254740991L)
                    || new HashSet<>(moderatedBoardIds).size()!=moderatedBoardIds.size()) throw AdminQuery.invalid();
        }
    }
}
