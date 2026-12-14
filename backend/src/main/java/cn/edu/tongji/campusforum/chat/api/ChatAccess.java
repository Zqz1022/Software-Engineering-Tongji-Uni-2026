package cn.edu.tongji.campusforum.chat.api;

public interface ChatAccess {
    boolean canOpen(long actorId, long targetId);
}
