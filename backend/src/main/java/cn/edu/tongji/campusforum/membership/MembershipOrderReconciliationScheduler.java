package cn.edu.tongji.campusforum.membership;

import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class MembershipOrderReconciliationScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(MembershipOrderReconciliationScheduler.class);
    private final MembershipOrderMapper orders;
    private final MembershipOrderRecoveryService recovery;
    private final Clock clock;
    private final boolean enabled;
    private static final LocalDateTime START = LocalDateTime.of(1000, 1, 1, 0, 0);
    private LocalDateTime afterExpiry = START;
    private String afterId = "";

    MembershipOrderReconciliationScheduler(MembershipOrderMapper orders, MembershipOrderRecoveryService recovery,
            Clock clock, @Value("${app.payments.reconcile-enabled:true}") boolean enabled) {
        this.orders = orders;
        this.recovery = recovery;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${app.payments.reconcile-fixed-delay-ms:60000}")
    void tick() {
        if (enabled) reconcileExpiredOrders();
    }

    void reconcileExpiredOrders() {
        var now = PaymentResultService.utc(clock.instant());
        var batch = orders.expired(now, afterExpiry, afterId);
        if (batch.isEmpty() && !afterId.isEmpty()) batch = orders.expired(now, START, "");
        boolean more = batch.size() == MembershipOrderMapper.BATCH_SIZE;
        afterExpiry = more ? batch.getLast().expiresAt() : START;
        afterId = more ? batch.getLast().id() : "";
        for (var order : batch) {
            try {
                recovery.reconcileExpiredOrder(order);
            } catch (Exception failure) {
                LOG.warn("Reconciliation failed orderId={} channel={} category={}",
                        order.id(), order.channel(), failure.getClass().getSimpleName());
            }
        }
    }
}
