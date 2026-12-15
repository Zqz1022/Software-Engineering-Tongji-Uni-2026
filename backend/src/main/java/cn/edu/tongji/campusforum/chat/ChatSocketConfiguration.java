package cn.edu.tongji.campusforum.chat;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.*;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

@Configuration
@EnableWebSocket
@EnableScheduling
public class ChatSocketConfiguration implements WebSocketConfigurer {
    private final ChatSocketHandler handler;
    private final ChatTickets tickets;
    private final AccountPolicy accounts;
    private final String origin;
    public ChatSocketConfiguration(ChatSocketHandler handler, ChatTickets tickets, AccountPolicy accounts,
            @Value("${app.chat.public-origin}") String origin) {
        this.handler = handler; this.tickets = tickets; this.accounts = accounts; this.origin = origin;
    }
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/api/v1/chat/events").setAllowedOrigins(origin)
                .addInterceptors(new HandshakeInterceptor() {
                    @Override
                    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                            WebSocketHandler target, Map<String, Object> attributes) {
                        if (!(request instanceof ServletServerHttpRequest servlet)) return reject(response, 403);
                        var http = servlet.getServletRequest();
                        var session = http.getSession(false);
                        var principal = http.getUserPrincipal();
                        if (session == null || principal == null) return reject(response, 401);
                        if (!origin.equals(http.getHeader("Origin")) || !"campus-chat.v1".equals(http.getHeader("Sec-WebSocket-Protocol"))) return reject(response, 403);
                        long user = Long.parseLong(principal.getName());
                        try { accounts.requireActive(user); }
                        catch (BusinessException denied) { return reject(response, 403); }
                        var query = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams();
                        if (query.get("ticket") == null || query.get("ticket").size() != 1
                                || !tickets.consume(query.getFirst("ticket"), user, session.getId())) return reject(response, 403);
                        attributes.put("userId", user); attributes.put("httpSessionId", session.getId());
                        return true;
                    }
                    @Override
                    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                            WebSocketHandler target, Exception exception) {}
                });
    }
    private static boolean reject(ServerHttpResponse response, int code) {
        response.setStatusCode(HttpStatus.valueOf(code)); return false;
    }
}
