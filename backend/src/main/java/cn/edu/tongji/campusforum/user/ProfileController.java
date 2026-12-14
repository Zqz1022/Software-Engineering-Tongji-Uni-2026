package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import cn.edu.tongji.campusforum.user.api.Campus;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.security.Principal;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ProfileController {
    private final UserService accounts;
    private final UserDirectory directory;
    private final ProfileService profiles;
    private final MembershipReader membership;
    private final Clock clock;

    public ProfileController(UserService accounts, UserDirectory directory, ProfileService profiles,
            MembershipReader membership, Clock clock) {
        this.accounts = accounts;
        this.directory = directory;
        this.profiles = profiles;
        this.membership = membership;
        this.clock = clock;
    }

    @GetMapping("/users/me/profile")
    public PublicUser me(Principal principal) {
        long actorId = requireActive(principal);
        return publicUser(directory.get(actorId));
    }

    @PatchMapping("/users/me/profile")
    public PublicUser update(Principal principal, @RequestBody ProfileUpdate input) {
        return publicUser(profiles.update(Long.parseLong(principal.getName()), input));
    }

    @GetMapping("/users/{userId}/profile")
    public PublicUser profile(Principal principal, @PathVariable long userId) {
        requireActive(principal);
        if (userId < 1 || userId > 9007199254740991L) {
            throw new BusinessException(400, "INVALID_REQUEST", "用户编号不正确");
        }
        return publicUser(directory.get(userId));
    }

    @GetMapping("/campuses")
    public CampusList campuses(Principal principal) {
        requireActive(principal);
        return new CampusList(Arrays.stream(Campus.values())
                .map(campus -> new CampusItem(campus, campus.displayName())).toList());
    }

    private long requireActive(Principal principal) {
        return accounts.requireActive(Long.parseLong(principal.getName())).id();
    }

    private PublicUser publicUser(UserBasic user) {
        return new PublicUser(user.id(), user.displayName(), user.avatarUrl(), user.campus(),
                membership.get(user.id(), clock.instant()));
    }

    public record PublicUser(long id, String displayName, String avatarUrl, Campus campus,
            MembershipView membership) {}
    public record CampusItem(Campus code, String name) {}
    public record CampusList(List<CampusItem> items) {}
}
