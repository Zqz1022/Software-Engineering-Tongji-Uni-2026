package cn.edu.tongji.campusforum.user.api;

public record UserBasic(long id, String displayName, String avatarUrl, Campus campus, String status) {}
