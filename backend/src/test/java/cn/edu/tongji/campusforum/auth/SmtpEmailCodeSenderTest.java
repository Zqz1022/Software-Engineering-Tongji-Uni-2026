package cn.edu.tongji.campusforum.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class SmtpEmailCodeSenderTest {
    @Test void addressesMailAndExplainsPurposeExpiryAndProjectIdentity() {
        var mail=mock(JavaMailSender.class);
        var sender=new SmtpEmailCodeSender(mail,"sender@example.com");
        sender.send("recipient@example.com",EmailAuthService.Purpose.RESET_PASSWORD,"012345");
        var capture=ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(capture.capture());
        var message=capture.getValue();
        assertThat(message.getFrom()).isEqualTo("sender@example.com");
        assertThat(message.getTo()).containsExactly("recipient@example.com");
        assertThat(message.getSubject()).contains("重置密码");
        assertThat(message.getText()).contains("012345","10 分钟","非学校官方服务");
    }
    @Test void mailFailureDoesNotExposeProviderErrorOrMailboxInResponse() {
        var mail=mock(JavaMailSender.class);
        doThrow(new MailSendException("private-provider-details@example.com")).when(mail).send(any(SimpleMailMessage.class));
        var sender=new SmtpEmailCodeSender(mail,"sender@example.com");
        assertThatThrownBy(() -> sender.send("recipient@example.com",EmailAuthService.Purpose.REGISTER,"012345"))
                .isInstanceOfSatisfying(BusinessException.class,error -> {
                    assertThat(error.status()).isEqualTo(503);
                    assertThat(error.code()).isEqualTo("MAIL_UNAVAILABLE");
                    assertThat(error.getMessage()).doesNotContain("example.com");
                    assertThat(error.getCause()).isNull();
                });
    }
    @Test void enabledVerificationRequiresSecretsAndDisabledVerificationNeedsNone() {
        var config=new EmailAuthConfiguration();
        assertThat(config.emailAuthSettings(false,"","","").enabled()).isFalse();
        assertThatThrownBy(() -> config.emailAuthSettings(true,"too-short","sender@example.com","secret"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> config.emailAuthSettings(true,"x".repeat(32),"","secret"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> config.emailAuthSettings(true,"x".repeat(32),"sender@example.com",""))
                .isInstanceOf(IllegalStateException.class);
        assertThat(config.emailAuthSettings(true,"x".repeat(32),"sender@example.com","secret").toString()).doesNotContain("xxxxx","secret");
    }
}
