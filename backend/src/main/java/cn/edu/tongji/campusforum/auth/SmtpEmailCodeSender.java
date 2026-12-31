package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpEmailCodeSender implements EmailCodeSender {
    private final JavaMailSender mail;
    private final String from;
    public SmtpEmailCodeSender(JavaMailSender mail, @Value("${spring.mail.username:}") String from) {
        this.mail = mail;
        this.from = from;
    }
    @Override public void send(String email, EmailAuthService.Purpose purpose, String code) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        String action = purpose == EmailAuthService.Purpose.REGISTER ? "注册账号" : "重置密码";
        message.setSubject("同济校园论坛 · " + action + "验证码");
        message.setText("你正在同济校园论坛" + action + "。\n\n验证码：" + code
                + "\n\n验证码 10 分钟内有效，仅可使用一次。请勿向他人透露。若非本人操作，请忽略此邮件。"
                + "\n\n同济校园论坛 · 2026 软件工程课程设计项目组（非学校官方服务）");
        try { mail.send(message); }
        catch (MailException failure) {
            // Provider exception text can contain mailbox addresses; never return or log it.
            throw new BusinessException(503, "MAIL_UNAVAILABLE", "邮件暂时发送失败，请稍后重试");
        }
    }
}
