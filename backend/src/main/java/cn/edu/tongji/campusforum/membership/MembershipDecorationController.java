package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/membership")
class MembershipDecorationController {
    private final MembershipDecorationService service;

    MembershipDecorationController(MembershipDecorationService service) {
        this.service = service;
    }

    record Items<T>(List<T> items) {}

    @GetMapping("/decorations")
    Items<MembershipDecoration> listDecorations(Principal principal,
            @RequestParam Map<String, String> params) {
        if (!params.isEmpty()) {
            throw new BusinessException(400, "INVALID_REQUEST", "查询装扮目录不接受查询参数");
        }
        return new Items<>(service.listDecorations(Long.parseLong(principal.getName())));
    }

    @PutMapping("/me/decoration")
    MembershipView setMyDecoration(Principal principal, @RequestBody DecorationChoice choice,
            @RequestParam Map<String, String> params) {
        if (!params.isEmpty()) {
            throw new BusinessException(400, "INVALID_REQUEST", "设置装扮不接受查询参数");
        }
        return service.setDecoration(Long.parseLong(principal.getName()), choice);
    }
}
