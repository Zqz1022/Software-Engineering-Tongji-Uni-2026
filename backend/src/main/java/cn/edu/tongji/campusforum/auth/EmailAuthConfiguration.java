package cn.edu.tongji.campusforum.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

@Configuration
public class EmailAuthConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    EmailAuthSettings emailAuthSettings(
            @Value("${app.email-auth.enabled:false}") boolean enabled,
            @Value("${app.email-auth.code-secret:}") String secret,
            @Value("${spring.mail.username:}") String username,
            @Value("${spring.mail.password:}") String password) {
        if (enabled && (secret.isBlank() || secret.length() < 32 || username.isBlank() || password.isBlank())) {
            throw new IllegalStateException("Email verification requires SMTP_USERNAME, SMTP_PASSWORD and EMAIL_CODE_SECRET (at least 32 characters)");
        }
        return new EmailAuthSettings(enabled, secret);
    }

    public record EmailAuthSettings(boolean enabled, String codeSecret) {
        @Override public String toString() { return "EmailAuthSettings[enabled=" + enabled + "]"; }
    }
}
