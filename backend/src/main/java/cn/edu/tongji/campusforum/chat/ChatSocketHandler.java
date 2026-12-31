package cn.edu.tongji.campusforum.chat;

import static cn.edu.tongji.campusforum.chat.ChatModels.*;
import static cn.edu.tongji.campusforum.chat.ChatRepository.*;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

/** One application instance. Every outbound frame rechecks the persisted HTTP session. */
@Component
public class ChatSocketHandler extends TextWebSocketHandler implements SubProtocolCapable {
    private static final Logger LOG = LoggerFactory.getLogger(ChatSocketHandler.class);
    private final Map<String, WebSocketSession> connections = new ConcurrentHashMap<>();
    private final SessionRepository<?> sessions;
    private final AccountPolicy accounts;
    private final ChatRepository repo;
    private final ObjectMapper json;
    private final Clock clock;
    private final cn.edu.tongji.campusforum.auth.EmailAuthService emailAuth;
    public ChatSocketHandler(SessionRepository<?> sessions, AccountPolicy accounts, ChatRepository repo,
            ObjectMapper json, Clock clock, cn.edu.tongji.campusforum.auth.EmailAuthService emailAuth) {
        this.emailAuth = emailAuth;
        this.sessions = sessions; this.accounts = accounts; this.repo = repo; this.json = json; this.clock = clock;
    }
    @Override public List<String> getSubProtocols() { return List.of("campus-chat.v1"); }
    @Override public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        connections.put(session.getId(), session);
        authorized(session);
    }
    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) { connections.remove(session.getId()); }
    @Override public void handleTransportError(WebSocketSession session, Throwable failure) throws IOException { close(session, 1011); }
    @Override protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException { close(session, 1008); }
    @Override protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) { try { close(session, 1008); } catch (IOException ignored) {} }

    private void close(WebSocketSession session, int code) throws IOException {
        connections.remove(session.getId());
        synchronized (session) { if (session.isOpen()) session.close(new CloseStatus(code)); }
    }
    @org.springframework.transaction.event.TransactionalEventListener(phase=org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT)
    public void accountRestricted(cn.edu.tongji.campusforum.user.api.AccountRestricted event) {
        for (WebSocketSession connection : connections.values()) {
            if (!Long.valueOf(event.userId()).equals(connection.getAttributes().get("userId"))) continue;
            try { close(connection,4403); }
            catch (IOException failure) { LOG.warn("Unable to close restricted account socket: {}",event.userId()); }
        }
    }
    private boolean authorized(WebSocketSession connection) throws IOException {
        var stored = sessions.findById((String) connection.getAttributes().get("httpSessionId"));
        long user = (Long) connection.getAttributes().get("userId");
        SecurityContext context = stored == null ? null : stored.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        if (context == null || context.getAuthentication() == null
                || !Long.toString(user).equals(context.getAuthentication().getName())) { close(connection, 4401); return false; }
        if (context.getAuthentication().getDetails() instanceof Long version && !emailAuth.currentVersion(user, version)) {
            close(connection, 4401); return false;
        }
        try { accounts.requireActive(user); }
        catch (BusinessException denied) { close(connection, 4403); return false; }
        return connection.isOpen();
    }
    private void send(WebSocketSession connection, Event event, Long conversation) throws IOException {
        synchronized (connection) {
            if (!authorized(connection)) return;
            long user = (Long) connection.getAttributes().get("userId");
            if (conversation != null) {
                Pair pair = repo.pair(conversation, false);
                if (pair == null || !pair.contains(user)) return;
            }
            connection.sendMessage(new TextMessage(json.writeValueAsString(event)));
        }
    }
    @Scheduled(fixedDelay = 200)
    public void deliver() {
        try {
            var pending = repo.jdbc().query("SELECT * FROM chat_outbox WHERE delivered_at IS NULL ORDER BY created_at,id LIMIT 200",
                    (rs, n) -> new Outgoing(rs.getString("id"), rs.getLong("recipient_id"), rs.getLong("conversation_id"),
                            rs.getString("event_type"), rs.getString("payload"), instant(rs, "created_at")));
            for (Outgoing row : pending) {
                Event event = new Event(row.id(), row.type(), row.created(), json.readTree(row.payload()));
                for (WebSocketSession connection : connections.values()) {
                    if ((Long) connection.getAttributes().get("userId") != row.recipient()) continue;
                    try { send(connection, event, row.conversation()); }
                    catch (IOException failure) { close(connection, 1011); }
                }
                repo.jdbc().update("UPDATE chat_outbox SET delivered_at=? WHERE id=?", utc(clock.instant()), row.id());
            }
        } catch (Exception failure) { LOG.warn("Chat outbox delivery deferred: {}", failure.getClass().getSimpleName()); }
    }
    @Scheduled(fixedDelay = 20000)
    public void heartbeat() {
        for (WebSocketSession connection : connections.values()) {
            try { send(connection, new Event(UUID.randomUUID().toString(), "heartbeat", clock.instant(), Map.of()), null); }
            catch (Exception failure) { try { close(connection, 1011); } catch (IOException ignored) {} }
        }
    }
    @Scheduled(fixedDelay = 60000)
    public void cleanup() {
        repo.jdbc().update("DELETE FROM chat_socket_ticket WHERE expires_at<?", utc(clock.instant()));
        repo.jdbc().update("DELETE FROM chat_outbox WHERE delivered_at IS NOT NULL AND delivered_at<?", utc(clock.instant().minusSeconds(86400)));
    }
    record Outgoing(String id, long recipient, long conversation, String type, String payload, java.time.Instant created) {}
}
