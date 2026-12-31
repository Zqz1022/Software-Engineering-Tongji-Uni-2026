package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.auth.EmailAuthConfiguration.EmailAuthSettings;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.UserAccount;
import cn.edu.tongji.campusforum.user.UserService;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailAuthService {
    public enum Purpose { REGISTER, RESET_PASSWORD }
    public record Identity(UserAccount user, long version) {}
    private record Credential(long userId, String passwordHash, long version) {}
    private record Challenge(String hash, LocalDateTime expires, int attempts) {}
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final PasswordEncoder passwords;
    private final UserService users;
    private final EmailCodeSender sender;
    private final EmailAuthSettings settings;
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash;

    public EmailAuthService(JdbcTemplate jdbc, Clock clock, PasswordEncoder passwords,
            UserService users, EmailCodeSender sender, EmailAuthSettings settings) {
        this.jdbc = jdbc; this.clock = clock; this.passwords = passwords;
        this.users = users; this.sender = sender; this.settings = settings;
        this.dummyHash = passwords.encode(HexFormat.of().formatHex(random.generateSeed(32)));
    }

    public static String normalizeEmail(String email) { return email.strip().toLowerCase(Locale.ROOT); }
    public boolean verificationEnabled() { return settings.enabled(); }
    private void requireEnabled() {
        if (!settings.enabled()) throw new BusinessException(503, "FEATURE_UNAVAILABLE", "邮箱验证暂未开放，请稍后再试");
    }

    @Transactional
    public void sendCode(String email, Purpose purpose) {
        requireEnabled();
        var credential = credential(email, false);
        if (purpose == Purpose.REGISTER && credential != null) {
            throw new BusinessException(409, "EMAIL_REGISTERED", "此邮箱已注册，请登录或找回密码");
        }
        // Unknown password-reset targets still receive a generic receipt without sending mail.
        if (purpose == Purpose.RESET_PASSWORD && credential == null) return;
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        jdbc.update("""
                INSERT INTO email_verification(email,purpose,code_hash,expires_at,attempts) VALUES (?,?,?,?,0)
                ON DUPLICATE KEY UPDATE code_hash=VALUES(code_hash),expires_at=VALUES(expires_at),attempts=0
                """, email, purpose.name(), codeHash(email, purpose, code), now().plusMinutes(10));
        sender.send(email, purpose, code);
        // Failed delivery rolls back replacement, preserving a previously delivered code.
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public Identity register(String email, String code, String password, String displayName) {
        requireEnabled();
        verify(email, Purpose.REGISTER, code);
        if (credential(email, true) != null) throw new BusinessException(409, "EMAIL_REGISTERED", "此邮箱已注册，请登录或重置密码");
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO app_user(display_name) VALUES (?)", java.sql.Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, displayName);
            return statement;
        }, keys);
        long userId = keys.getKey().longValue();
        jdbc.update("INSERT INTO email_credential(user_id,email,password_hash) VALUES (?,?,?)", userId, email, passwords.encode(password));
        consume(email, Purpose.REGISTER);
        return new Identity(users.requireActive(userId), 1);
    }

    @Transactional(readOnly = true)
    public Identity login(String email, String password) {
        var credential = credential(email, false);
        boolean matches = passwords.matches(password, credential == null ? dummyHash : credential.passwordHash());
        if (!matches || credential == null) throw new BusinessException(401, "INVALID_CREDENTIALS", "邮箱或密码不正确");
        return new Identity(users.requireActive(credential.userId()), credential.version());
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public void resetPassword(String email, String code, String password) {
        requireEnabled();
        verify(email, Purpose.RESET_PASSWORD, code);
        var credential = credential(email, true);
        if (credential == null) throw invalidCode();
        jdbc.update("UPDATE email_credential SET password_hash=?,version=version+1 WHERE user_id=?", passwords.encode(password), credential.userId());
        consume(email, Purpose.RESET_PASSWORD);
        jdbc.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME=?", Long.toString(credential.userId()));
    }

    public boolean currentVersion(long userId, long version) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM email_credential WHERE user_id=? AND version=?)", Boolean.class, userId, version));
    }

    private Credential credential(String email, boolean lock) {
        var found = jdbc.query("SELECT user_id,password_hash,version FROM email_credential WHERE email=?" + (lock ? " FOR UPDATE" : ""),
                (rs,n) -> new Credential(rs.getLong(1),rs.getString(2),rs.getLong(3)), email);
        return found.isEmpty() ? null : found.getFirst();
    }
    private void verify(String email, Purpose purpose, String code) {
        var found = jdbc.query("SELECT code_hash,expires_at,attempts FROM email_verification WHERE email=? AND purpose=? FOR UPDATE",
                (rs,n) -> new Challenge(rs.getString(1),rs.getObject(2,LocalDateTime.class),rs.getInt(3)), email, purpose.name());
        if (found.isEmpty()) throw invalidCode();
        var challenge = found.getFirst();
        if (!challenge.expires().isAfter(now()) || challenge.attempts() >= 5) throw invalidCode();
        if (!MessageDigest.isEqual(challenge.hash().getBytes(StandardCharsets.US_ASCII), codeHash(email,purpose,code).getBytes(StandardCharsets.US_ASCII))) {
            jdbc.update("UPDATE email_verification SET attempts=attempts+1 WHERE email=? AND purpose=?", email, purpose.name());
            throw invalidCode();
        }
    }
    private void consume(String email, Purpose purpose) {
        jdbc.update("DELETE FROM email_verification WHERE email=? AND purpose=?", email,purpose.name());
    }
    private String codeHash(String email, Purpose purpose, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(settings.codeSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((email + "\n" + purpose.name() + "\n" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) { throw new IllegalStateException(exception); }
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private static BusinessException invalidCode() { return new BusinessException(400, "INVALID_VERIFICATION_CODE", "验证码不正确、已过期或已失效，请重新获取"); }
}
