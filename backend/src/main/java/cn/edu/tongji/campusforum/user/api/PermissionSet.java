package cn.edu.tongji.campusforum.user.api;

import java.util.List;

public record PermissionSet(boolean administrator, List<Long> moderatedBoardIds) {
    public boolean canModerate(long boardId) {
        return administrator || moderatedBoardIds.contains(boardId);
    }
    public boolean canModerate() { return administrator || !moderatedBoardIds.isEmpty(); }
}
