package cn.edu.tongji.campusforum.notifications;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.notifications.api.SystemNotifications;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService implements SystemNotifications {
    private final NotificationMapper messages;
    private final AccountPolicy accounts;
    private final Clock clock;
    public NotificationService(NotificationMapper messages, AccountPolicy accounts, Clock clock) {
        this.messages=messages; this.accounts=accounts; this.clock=clock;
    }
    // Governance holds the recipient's user lock before content/report locks; no reverse lock acquisition.
    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public void reportUpheld(long recipientId, long auditId, String type, long targetId, String label, String reason) {
        if ("MESSAGE".equals(type)) {
            messages.insert(recipientId,auditId,type,targetId,"私信举报","私信举报处理通知",
                    "你发送的私信经核查违反社区交流规范，账号已被限制。",clock.instant().truncatedTo(ChronoUnit.MILLIS));
            return;
        }
        String kind = "POST".equals(type) ? "帖子" : "评论";
        messages.insert(recipientId, auditId, type, targetId, label, "你的" + kind + "举报成立",
                "你的" + kind + "经核查违反社区规范，已作隐藏处理。处理理由：" + reason,
                clock.instant().truncatedTo(ChronoUnit.MILLIS));
    }
    @Transactional(readOnly=true)
    public SystemNotification.Page list(long actorId, long page, int size) {
        accounts.requireActive(actorId);
        if (page < 1 || page > 9007199254740991L || size < 1 || size > 100) throw invalid();
        long count=messages.count(actorId), offset=(page-1)*size;
        return new SystemNotification.Page(offset >= count ? List.of() : messages.list(actorId,size,offset),page,size,count);
    }
    @Transactional(readOnly=true)
    public SystemNotification.Unread unread(long actorId) {
        accounts.requireActive(actorId);
        return new SystemNotification.Unread(messages.unread(actorId));
    }
    @Transactional
    public SystemNotification read(long actorId, long id) {
        accounts.lockUsers(Set.of(actorId));
        accounts.requireActive(actorId);
        if (id < 1 || id > 9007199254740991L) throw invalid();
        if (messages.read(actorId,id,clock.instant().truncatedTo(ChronoUnit.MILLIS)) == 0)
            throw new BusinessException(404,"NOT_FOUND","系统消息不存在");
        return messages.own(actorId,id);
    }
    private static BusinessException invalid() {
        return new BusinessException(400,"INVALID_REQUEST","系统消息参数不正确");
    }
}
