package cn.edu.tongji.campusforum.chat.api;

import java.time.Instant;
import java.util.List;

public interface ChatEvidence {
    MessageEvidence snapshotReceived(long actorId, List<Long> messageIds);
    record EvidenceMessage(long id, long sequence, String body, Instant createdAt) {}
    record MessageEvidence(long conversationId, long senderId, List<EvidenceMessage> messages) {}
}
