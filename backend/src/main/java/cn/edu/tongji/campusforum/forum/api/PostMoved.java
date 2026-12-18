package cn.edu.tongji.campusforum.forum.api;

/** Moderation handles this synchronously in the edit transaction, including reports on comments. */
public record PostMoved(long postId, long newBoardId) {}
