package cn.edu.tongji.campusforum.auth;

public interface EmailCodeSender {
    void send(String email, EmailAuthService.Purpose purpose, String code);
}
