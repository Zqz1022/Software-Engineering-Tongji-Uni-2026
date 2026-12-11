package cn.edu.tongji.campusforum;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.sql.DriverManager;
import java.util.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import tools.jackson.databind.ObjectMapper;

/** Explicit test-classpath launcher: no additional login endpoint or production fixture. */
public class ChatLoadHarness {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        var context = new SpringApplicationBuilder(CampusForumApplication.class).profiles("test")
                .properties("server.address=127.0.0.1")
                .initializers(application -> application.addBeanFactoryPostProcessor(factory -> {
                    var env = application.getEnvironment();
                    String url = env.getRequiredProperty("spring.datasource.url");
                    validateDatabaseUrl(url);
                    // Runs before datasource/Flyway/session beans: a bad target cannot
                    // receive migrations or fixture writes before the safety check.
                    try (var connection = DriverManager.getConnection(url,
                            env.getRequiredProperty("spring.datasource.username"),
                            env.getRequiredProperty("spring.datasource.password"));
                         var statement = connection.createStatement();
                         var result = statement.executeQuery("SELECT DATABASE()")) {
                        if (!result.next() || !"campus_forum_test".equals(result.getString(1))) {
                            throw new IllegalStateException("Load harness requires isolated campus_forum_test");
                        }
                    } catch (java.sql.SQLException failure) {
                        throw new IllegalStateException("Cannot verify isolated load database", failure);
                    }
                })).run(args);
        var jdbc = context.getBean(JdbcTemplate.class);
        String database = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (!"campus_forum_test".equals(database)) {
            context.close(); throw new IllegalStateException("Load harness requires isolated campus_forum_test database");
        }
        var repository = (SessionRepository<Session>) (SessionRepository<?>) context.getBean(JdbcIndexedSessionRepository.class);
        List<Map<String, Object>> clients = new ArrayList<>();
        for (long id = 2001; id <= 2020; id++) {
            jdbc.update("INSERT INTO app_user(id,display_name,status) VALUES (?,?,'ACTIVE') ON DUPLICATE KEY UPDATE status='ACTIVE'", id, "负载用户"+(id-2000));
            var session = repository.createSession(); session.setMaxInactiveInterval(Duration.ofMinutes(30));
            var security = SecurityContextHolder.createEmptyContext();
            security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(Long.toString(id), null,
                    List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
            repository.save(session);
            clients.add(Map.of("id", id, "cookie", Base64.getEncoder().encodeToString(session.getId().getBytes(StandardCharsets.UTF_8))));
        }
        Path output = Path.of(System.getProperty("chat.load.sessions", "target/chat-load-sessions.json"));
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.writeString(output, context.getBean(ObjectMapper.class).writeValueAsString(clients));
        System.out.println("CHAT_LOAD_READY: 20 distinct users; sessions stored in local test output (do not publish)");
    }
    static void validateDatabaseUrl(String url) {
        if (url == null || !url.matches("^jdbc:mysql://(127\\.0\\.0\\.1|localhost):3308/campus_forum_test(?:\\?.*)?$")) {
            throw new IllegalStateException("Load harness only accepts local port 3308 campus_forum_test");
        }
    }
}
