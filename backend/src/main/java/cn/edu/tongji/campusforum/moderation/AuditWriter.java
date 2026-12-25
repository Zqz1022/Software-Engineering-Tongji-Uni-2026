package cn.edu.tongji.campusforum.moderation;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditWriter {
    private final AuditMapper audits;
    private final Clock clock;
    public AuditWriter(AuditMapper audits, Clock clock) { this.audits = audits; this.clock = clock; }
    @Transactional(propagation = Propagation.MANDATORY)
    public Audit append(long actorId, String action, String targetType, String targetId, String reason) {
        var row = new AuditMapper.NewAudit(actorId, action, targetType, targetId, reason,
                clock.instant().truncatedTo(ChronoUnit.MILLIS));
        audits.insert(row);
        return new Audit(row.id, actorId, action, targetType, targetId, reason, row.now, "SUCCEEDED", null, null);
    }
    @Transactional(propagation = Propagation.MANDATORY)
    public Audit appendMembership(long actorId, long userId, String reason,
            Instant previousExpiresAt, Instant newExpiresAt) {
        var row = new AuditMapper.NewAudit(actorId, "ADJUST_MEMBERSHIP_EXPIRY", "USER",
                Long.toString(userId), reason, clock.instant().truncatedTo(ChronoUnit.MILLIS));
        row.previousExpiresAt = previousExpiresAt;
        row.newExpiresAt = newExpiresAt;
        audits.insert(row);
        return new Audit(row.id, actorId, row.action, row.targetType, row.targetId, reason, row.now,
                "SUCCEEDED", previousExpiresAt, newExpiresAt);
    }
    public record Audit(long id, long actorId, String action, String targetType, String targetId,
            String reason, Instant createdAt, String result, Instant previousExpiresAt, Instant newExpiresAt) {}
}
