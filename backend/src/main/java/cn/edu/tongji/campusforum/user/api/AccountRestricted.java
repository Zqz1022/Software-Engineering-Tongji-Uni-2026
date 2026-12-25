package cn.edu.tongji.campusforum.user.api;

/** Published in the account transaction; consumers act only after a successful commit. */
public record AccountRestricted(long userId) {}
