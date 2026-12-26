package cn.edu.tongji.campusforum.membership;

record WechatNotificationHeaders(String timestamp, String nonce, String serial, String signature) {}
