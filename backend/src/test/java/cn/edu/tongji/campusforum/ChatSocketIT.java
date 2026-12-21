package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.*;

import cn.edu.tongji.campusforum.chat.ChatService;
import cn.edu.tongji.campusforum.chat.ChatSocketHandler;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ChatSocketIT {
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ChatService chat;
    @Autowired ChatSocketHandler handler;
    List<WebSocket> sockets = new ArrayList<>();
    URI url(String path) { return URI.create("http://127.0.0.1:" + port + "/api/v1" + path); }

    @BeforeEach @AfterEach void clean() {
        for (WebSocket socket : sockets) socket.abort(); sockets.clear();
        // US-15 evidence references messages. Remove disposable report fixtures before chat fixtures.
        jdbc.update("DELETE e FROM moderation_evidence e JOIN moderation_report r ON r.id=e.report_id WHERE r.target_type='MESSAGE'");
        jdbc.update("DELETE FROM moderation_report WHERE target_type='MESSAGE'");
        jdbc.update("DELETE FROM chat_outbox"); jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_read_position"); jdbc.update("DELETE FROM chat_conversation");
        jdbc.update("DELETE FROM chat_block"); jdbc.update("DELETE FROM chat_socket_ticket");
        jdbc.update("DELETE FROM SPRING_SESSION");
        jdbc.update("UPDATE app_user SET status='ACTIVE' WHERE id BETWEEN 1001 AND 1004");
    }
    HttpClient login(long user) throws Exception {
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(10)).build();
        request(client, "POST", "/dev/session", Map.of("userId", user)); return client;
    }
    HttpResponse<String> request(HttpClient client, String method, String path, Object body) throws Exception {
        var builder = HttpRequest.newBuilder(url(path)).timeout(Duration.ofSeconds(10));
        if (!method.equals("GET")) {
            var csrf = json.readTree(client.send(HttpRequest.newBuilder(url("/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString()).body());
            builder.header(csrf.get("headerName").asText(), csrf.get("token").asText());
        }
        builder.header("Content-Type", "application/json").method(method,
                body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
    String ticket(HttpClient client) throws Exception {
        var response = request(client, "POST", "/chat/socket-tickets", null);
        assertThat(response.statusCode()).isEqualTo(201); return json.readTree(response.body()).get("ticket").asText();
    }
    CompletableFuture<WebSocket> connect(HttpClient client, String ticket, String origin, String protocol, Inbox inbox) {
        var builder = client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10));
        if (origin != null) builder.header("Origin", origin);
        if (protocol != null) builder.subprotocols(protocol);
        return builder.buildAsync(URI.create("ws://127.0.0.1:"+port+"/api/v1/chat/events?ticket="+ticket), inbox)
                .thenApply(socket -> { sockets.add(socket); return socket; });
    }
    Inbox connect(HttpClient client) throws Exception {
        var inbox = new Inbox(); connect(client, ticket(client), "http://127.0.0.1:5173", "campus-chat.v1", inbox).get(10, TimeUnit.SECONDS); return inbox;
    }
    JsonNode event(Inbox inbox, String type) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            String frame = inbox.frames.poll(1, TimeUnit.SECONDS);
            if (frame != null) { var value = json.readTree(frame); if (value.get("type").asText().equals(type)) return value; }
        }
        throw new AssertionError("No " + type + " event");
    }
    void forbidden(CompletableFuture<WebSocket> connection, int code) {
        assertThatThrownBy(() -> connection.get(10, TimeUnit.SECONDS)).hasCauseInstanceOf(WebSocketHandshakeException.class)
                .satisfies(error -> assertThat(((WebSocketHandshakeException) error.getCause()).getResponse().statusCode()).isEqualTo(code));
    }
    @Test void authenticatedSocketsOnlyReceiveTheirConversationAndReadEventIsPrivate() throws Exception {
        long id = chat.open(1001, 1002).id();
        var a = login(1001); var b = login(1002); var c = login(1003);
        Inbox sender = connect(a); Inbox receiver = connect(b); Inbox outsider = connect(c);
        String key = UUID.randomUUID().toString();
        var response = request(a, "POST", "/chat/conversations/"+id+"/messages", Map.of("body", "在线可见", "clientRequestId", key));
        assertThat(response.statusCode()).isEqualTo(200);
        var delivered = event(receiver, "message.created");
        assertThat(delivered.get("payload").get("clientRequestId").asText()).isEqualTo(key);
        assertThat(event(sender, "message.created").get("payload").get("id").asLong()).isEqualTo(delivered.get("payload").get("id").asLong());
        request(b, "PUT", "/chat/conversations/"+id+"/read", Map.of("readUpToSequence", 1));
        assertThat(event(receiver, "read.updated").get("payload").get("unreadCount").asLong()).isZero();
        Thread.sleep(300);
        assertThat(outsider.frames.stream().map(json::readTree).filter(e -> !e.get("type").asText().equals("heartbeat"))).isEmpty();
        assertThat(sender.frames.stream().map(json::readTree).filter(e -> e.get("type").asText().equals("read.updated"))).isEmpty();
    }
    @Test void handshakeRejectsTicketReuseDifferentSessionExpiryOriginAndProtocol() throws Exception {
        var a = login(1001); var anotherSession = login(1001); String key = ticket(a);
        forbidden(connect(anotherSession, key, "http://127.0.0.1:5173", "campus-chat.v1", new Inbox()), 403);
        connect(a, key, "http://127.0.0.1:5173", "campus-chat.v1", new Inbox()).get(10, TimeUnit.SECONDS);
        forbidden(connect(a, key, "http://127.0.0.1:5173", "campus-chat.v1", new Inbox()), 403);
        forbidden(connect(a, ticket(a), "https://evil.example", "campus-chat.v1", new Inbox()), 403);
        forbidden(connect(a, ticket(a), null, "campus-chat.v1", new Inbox()), 403);
        forbidden(connect(a, ticket(a), "http://127.0.0.1:5173", "wrong", new Inbox()), 403);
        String expired = ticket(a); jdbc.update("UPDATE chat_socket_ticket SET expires_at='2000-01-01 00:00:00'");
        forbidden(connect(a, expired, "http://127.0.0.1:5173", "campus-chat.v1", new Inbox()), 403);
        forbidden(connect(HttpClient.newHttpClient(), key, "http://127.0.0.1:5173", "campus-chat.v1", new Inbox()), 401);
    }
    @Test void logoutRestrictionAndExpiryRevokeOpenSocketsBeforeAnotherBusinessEvent() throws Exception {
        var a = login(1001); var b = login(1002); var c = login(1003);
        Inbox loggedOut = connect(a); Inbox restricted = connect(b); Inbox expired = connect(c);
        request(a, "POST", "/auth/logout", null);
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1002");
        assertThat(jdbc.update("UPDATE SPRING_SESSION SET LAST_ACCESS_TIME=0,MAX_INACTIVE_INTERVAL=1,EXPIRY_TIME=0 WHERE PRINCIPAL_NAME='1003'")).isEqualTo(1);
        handler.heartbeat();
        assertThat(loggedOut.closed.get(5, TimeUnit.SECONDS)).isEqualTo(4401);
        assertThat(restricted.closed.get(5, TimeUnit.SECONDS)).isEqualTo(4403);
        assertThat(expired.closed.get(5, TimeUnit.SECONDS)).isEqualTo(4401);
        assertThat(request(b, "POST", "/chat/socket-tickets", null).statusCode()).isEqualTo(403);
    }
    @Test void websocketNeverAcceptsBusinessWrites() throws Exception {
        var a = login(1001); var inbox = new Inbox();
        var socket = connect(a, ticket(a), "http://127.0.0.1:5173", "campus-chat.v1", inbox).get(10, TimeUnit.SECONDS);
        socket.sendText("{\"type\":\"send\",\"body\":\"不允许\"}", true).get(5, TimeUnit.SECONDS);
        assertThat(inbox.closed.get(5, TimeUnit.SECONDS)).isEqualTo(1008);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message", Long.class)).isZero();
    }
    static class Inbox implements WebSocket.Listener {
        final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        final StringBuilder partial = new StringBuilder();
        @Override public void onOpen(WebSocket socket) { socket.request(1); }
        @Override public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            partial.append(data); if (last) { frames.add(partial.toString()); partial.setLength(0); }
            socket.request(1); return null;
        }
        @Override public CompletionStage<?> onClose(WebSocket socket, int code, String reason) { closed.complete(code); return null; }
        @Override public void onError(WebSocket socket, Throwable error) { closed.completeExceptionally(error); }
    }
}
