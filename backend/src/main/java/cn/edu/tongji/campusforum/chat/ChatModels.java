package cn.edu.tongji.campusforum.chat;

import cn.edu.tongji.campusforum.membership.api.MembershipView;
import cn.edu.tongji.campusforum.user.api.Campus;
import java.time.Instant;
import java.util.List;

public final class ChatModels {
    private ChatModels() {}
    public record Pair(long id, long userLowId, long userHighId, long lastSequence, Instant createdAt) {
        public boolean contains(long user) { return user == userLowId || user == userHighId; }
        public long peer(long user) { return user == userLowId ? userHighId : userLowId; }
    }
    public record PublicUser(long id, String displayName, String avatarUrl, Campus campus,
            MembershipView membership) {}
    public record Message(long id, long conversationId, long sequence, long senderId,
            String clientRequestId, String body, Instant createdAt) {}
    public record Conversation(long id, PublicUser peer, Message lastMessage, long lastSequence,
            long readUpToSequence, long unreadCount, boolean canSend, boolean blockedByMe,
            Instant createdAt) {}
    public record Page<T>(List<T> items, long page, int size, long total) {}
    public record Window(List<Message> items, long highWatermark, boolean hasMore,
            Long nextBeforeSequence, Long nextAfterSequence) {}
    public record Block(PublicUser user, Instant createdAt) {}
    public record SocketTicket(String ticket, Instant expiresAt, String webSocketPath) {}
    public record Event(String eventId, String type, Instant occurredAt, Object payload) {}
}
