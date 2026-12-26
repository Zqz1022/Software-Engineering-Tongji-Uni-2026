package cn.edu.tongji.campusforum.membership;

import java.util.List;

record MembershipOrderPage(List<MembershipOrder> items, long page, int size, long total) {}
