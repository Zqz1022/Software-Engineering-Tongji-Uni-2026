package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.user.UserAccount;
import cn.edu.tongji.campusforum.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"dev", "test"})
@ConditionalOnProperty(name = "app.dev-login.enabled", havingValue = "true")
public class DevSessionController {
    private final UserService users;
    private final SessionLoginService sessions;

    public DevSessionController(UserService users, SessionLoginService sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    @PostMapping("/api/v1/dev/session")
    public UserAccount login(@Valid @RequestBody LoginRequest input,
            HttpServletRequest request, HttpServletResponse response) {
        UserAccount user = users.requireActive(input.userId());
        return sessions.login(user, null, request, response);
    }

    public record LoginRequest(@NotNull @Min(1001) @Max(1006) Long userId) {}
}
