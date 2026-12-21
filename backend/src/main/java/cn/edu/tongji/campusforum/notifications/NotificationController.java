package cn.edu.tongji.campusforum.notifications;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.security.Principal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications=notifications; }
    @GetMapping
    public SystemNotification.Page list(Principal principal, @RequestParam MultiValueMap<String,String> params) {
        return notifications.list(Long.parseLong(principal.getName()), number(params,"page",1), (int)number(params,"size",20));
    }
    @GetMapping("/unread-count")
    public SystemNotification.Unread unread(Principal principal) { return notifications.unread(Long.parseLong(principal.getName())); }
    @PostMapping("/{id}/read")
    public SystemNotification read(Principal principal, @PathVariable long id) { return notifications.read(Long.parseLong(principal.getName()),id); }
    private static long number(MultiValueMap<String,String> params,String name,long fallback) {
        var values=params.get(name);
        if (values==null) return fallback;
        try {
            if (values.size()!=1) throw new NumberFormatException();
            long value=Long.parseLong(values.getFirst());
            if (value<1 || value>(name.equals("size")?100:9007199254740991L)) throw new NumberFormatException();
            return value;
        } catch(NumberFormatException ex) { throw new BusinessException(400,"INVALID_REQUEST","分页参数不正确"); }
    }
}
