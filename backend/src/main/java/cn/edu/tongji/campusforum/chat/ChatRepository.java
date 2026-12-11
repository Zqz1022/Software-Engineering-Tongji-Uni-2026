package cn.edu.tongji.campusforum.chat;

import static cn.edu.tongji.campusforum.chat.ChatModels.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class ChatRepository {
    final JdbcTemplate jdbc;
    private final ObjectMapper json;
    static final RowMapper<Pair> PAIR = (rs, row) -> new Pair(rs.getLong("id"),
            rs.getLong("user_low_id"), rs.getLong("user_high_id"), rs.getLong("last_sequence"), instant(rs, "created_at"));
    static final RowMapper<Message> MESSAGE = (rs, row) -> new Message(rs.getLong("id"),
            rs.getLong("conversation_id"), rs.getLong("sequence"), rs.getLong("sender_id"),
            rs.getString("client_request_id"), rs.getString("body"), instant(rs, "created_at"));

    public ChatRepository(JdbcTemplate jdbc, ObjectMapper json) { this.jdbc = jdbc; this.json = json; }
    // Access through a method: @Repository may be an exception-translation proxy.
    public JdbcTemplate jdbc() { return jdbc; }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }
    static LocalDateTime utc(Instant time) { return LocalDateTime.ofInstant(time, ZoneOffset.UTC); }
    Pair pair(long id, boolean lock) {
        return jdbc.query("SELECT * FROM chat_conversation WHERE id=?" + (lock ? " FOR UPDATE" : ""), PAIR, id)
                .stream().findFirst().orElse(null);
    }
    Pair between(long a, long b) {
        return jdbc.query("SELECT * FROM chat_conversation WHERE user_low_id=? AND user_high_id=?",
                PAIR, Math.min(a, b), Math.max(a, b)).stream().findFirst().orElse(null);
    }
    boolean blocked(long a, long b) {
        return count("SELECT COUNT(*) FROM chat_block WHERE (owner_id=? AND target_id=?) OR (owner_id=? AND target_id=?)",
                a, b, b, a) > 0;
    }
    long count(String sql, Object... args) { return jdbc.queryForObject(sql, Long.class, args); }
    long read(long conversation, long user) {
        return jdbc.queryForObject("SELECT read_up_to_sequence FROM chat_read_position WHERE conversation_id=? AND user_id=?",
                Long.class, conversation, user);
    }
    long unread(long conversation, long user, long read) {
        return count("SELECT COUNT(*) FROM chat_message WHERE conversation_id=? AND sender_id<>? AND sequence>?",
                conversation, user, read);
    }
    Message byRequest(long user, String key) {
        return jdbc.query("SELECT * FROM chat_message WHERE sender_id=? AND client_request_id=?", MESSAGE, user, key)
                .stream().findFirst().orElse(null);
    }
    Message last(Pair pair) {
        return jdbc.query("SELECT * FROM chat_message WHERE conversation_id=? AND sequence=?", MESSAGE,
                pair.id(), pair.lastSequence()).stream().findFirst().orElse(null);
    }
    void event(long recipient, long conversation, String type, Long messageId, Object payload, Instant now) {
        jdbc.update("""
                INSERT INTO chat_outbox(id,recipient_id,conversation_id,event_type,message_id,payload,created_at)
                VALUES (?,?,?,?,?,?,?)
                """, UUID.randomUUID().toString(), recipient, conversation, type, messageId,
                json.writeValueAsString(payload), utc(now));
    }
    void changed(Pair pair, Instant now) {
        for (long user : List.of(pair.userLowId(), pair.userHighId())) {
            event(user, pair.id(), "conversation.changed", null, java.util.Map.of("conversationId", pair.id()), now);
        }
    }
}
