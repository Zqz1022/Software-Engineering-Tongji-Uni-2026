package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.security.Principal;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@RestController
@RequestMapping("/api/v1/users")
public class AvatarController {
    private final UserService accounts;
    private final AvatarImageProcessor images;
    private final AvatarService avatars;

    public AvatarController(UserService accounts, AvatarImageProcessor images, AvatarService avatars) {
        this.accounts = accounts;
        this.images = images;
        this.avatars = avatars;
    }

    @PutMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AvatarResponse upload(Principal principal, MultipartHttpServletRequest request) {
        long actorId = accounts.requireActive(Long.parseLong(principal.getName())).id();
        var files = request.getMultiFileMap();
        var selected = files.get("file");
        if (files.size() != 1 || selected == null || selected.size() != 1 || !request.getParameterMap().isEmpty()) {
            throw new BusinessException(400, "INVALID_REQUEST", "请只提交一张头像图片");
        }
        // Decode outside the transaction; save rechecks status under the user row lock.
        return new AvatarResponse(avatars.save(actorId, images.normalize(selected.getFirst())));
    }

    @GetMapping("/{userId}/avatar")
    public ResponseEntity<byte[]> image(Principal principal, @PathVariable long userId, @RequestParam("v") String version) {
        accounts.requireActive(Long.parseLong(principal.getName()));
        if (userId < 1 || userId > 9007199254740991L
                || !version.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new BusinessException(400, "INVALID_REQUEST", "头像地址不正确");
        }
        byte[] bytes = avatars.read(userId, version);
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .contentLength(bytes.length).body(bytes);
    }

    public record AvatarResponse(String avatarUrl) {}
}
