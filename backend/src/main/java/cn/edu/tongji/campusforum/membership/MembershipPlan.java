package cn.edu.tongji.campusforum.membership;

record MembershipPlan(long id, String name, long priceFen, String currency, int durationDays, boolean enabled) {}
