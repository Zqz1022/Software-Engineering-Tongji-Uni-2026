package cn.edu.tongji.campusforum.moderation.api;

public interface ReportScopeUpdater {
    void movePublicContentScope(long postId, long newBoardId);
}
