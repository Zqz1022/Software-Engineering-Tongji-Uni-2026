package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.UserAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth/email")
public class EmailAuthController {
    private final EmailAuthService auth;
    private final AuthRateLimiter limits;
    private final SessionLoginService sessions;
    public EmailAuthController(EmailAuthService auth, AuthRateLimiter limits, SessionLoginService sessions) {
        this.auth = auth; this.limits = limits; this.sessions = sessions;
    }
    @PostMapping("/codes")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CodeReceipt sendCode(@Valid @RequestBody CodeRequest input) {
        limits.acquire("send:global", 100, 3600);
        limits.acquire("send:cooldown:" + input.email(), 1, 60);
        limits.acquire("send:hour:" + input.email(), 5, 3600);
        auth.sendCode(input.email(), input.purpose());
        return new CodeReceipt(60);
    }
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserAccount register(@Valid @RequestBody Registration input, HttpServletRequest request, HttpServletResponse response) {
        limitVerification(input.email());
        var identity = auth.register(input.email(), input.code(), input.password(), input.displayName());
        return sessions.login(identity.user(), identity.version(), request, response);
    }
    @PostMapping("/login")
    public UserAccount login(@Valid @RequestBody Login input, HttpServletRequest request, HttpServletResponse response) {
        limits.acquire("login:global", 300, 60);
        limits.acquire("login:" + input.email(), 10, 900);
        var identity = auth.login(input.email(), input.password());
        return sessions.login(identity.user(), identity.version(), request, response);
    }
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody PasswordReset input) {
        limitVerification(input.email());
        auth.resetPassword(input.email(), input.code(), input.password());
    }
    private void limitVerification(String email) {
        limits.acquire("verify:global", 300, 60);
        limits.acquire("verify:" + email, 20, 900);
    }
    private static String normalize(String email) { return email == null ? null : EmailAuthService.normalizeEmail(email); }
    public record CodeReceipt(int retryAfterSeconds) {}

    public record CodeRequest(
            @NotBlank @Email @Size(max=254) @Pattern(regexp="[\\x21-\\x7E]+") String email,
            @NotNull EmailAuthService.Purpose purpose) {
        public CodeRequest { email = normalize(email); }
    }
    public record Registration(
            @NotBlank @Email @Size(max=254) @Pattern(regexp="[\\x21-\\x7E]+") String email,
            @NotNull @Pattern(regexp="[0-9]{6}") String code,
            @NotBlank @Size(min=8,max=64) String password,
            @NotBlank String displayName) {
        public Registration {
            email = normalize(email);
            if (displayName != null) {
                displayName = displayName.replaceAll("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$", "");
                int length = displayName.codePointCount(0,displayName.length());
                if (length < 2 || length > 40) throw new BusinessException(400,"INVALID_REQUEST","昵称需为 2—40 个字符");
            }
        }
        @Override public String toString() { return "Registration[redacted]"; }
    }
    public record Login(
            @NotBlank @Email @Size(max=254) @Pattern(regexp="[\\x21-\\x7E]+") String email,
            @NotBlank @Size(min=8,max=64) String password) {
        public Login { email = normalize(email); }
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record PasswordReset(
            @NotBlank @Email @Size(max=254) @Pattern(regexp="[\\x21-\\x7E]+") String email,
            @NotNull @Pattern(regexp="[0-9]{6}") String code,
            @NotBlank @Size(min=8,max=64) String password) {
        public PasswordReset { email = normalize(email); }
        @Override public String toString() { return "PasswordReset[redacted]"; }
    }
}
