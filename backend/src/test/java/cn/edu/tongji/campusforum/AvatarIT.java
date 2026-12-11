package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import jakarta.servlet.http.Cookie;
import cn.edu.tongji.campusforum.user.AvatarService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AvatarIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    @Autowired AvatarService avatars;
    @Autowired PlatformTransactionManager transactions;

    @BeforeEach
    @AfterEach
    void fixtures() {
        jdbc.update("DELETE FROM SPRING_SESSION");
        jdbc.update("DELETE FROM user_avatar WHERE user_id BETWEEN 1001 AND 1004");
        jdbc.update("DELETE FROM membership_entitlement WHERE user_id BETWEEN 1001 AND 1004");
        jdbc.update("UPDATE app_user SET status='ACTIVE', avatar_url=NULL WHERE id BETWEEN 1001 AND 1004");
    }

    @Test
    void savesServesAndReplacesOnlyOwnAvatarAcrossLogins() throws Exception {
        Cookie session = login(1001);
        jdbc.update("INSERT INTO membership_entitlement VALUES(1001, '2099-01-01', NULL, UTC_TIMESTAMP(3))");
        var membershipBefore = jdbc.queryForMap("SELECT * FROM membership_entitlement WHERE user_id=1001");
        var userBefore = jdbc.queryForMap("SELECT display_name,campus,status FROM app_user WHERE id=1001");
        String url = savedUrl(upload(session, png()));
        byte[] bytes = mvc.perform(get(url).cookie(session)).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff")).andReturn().getResponse().getContentAsByteArray();
        var image = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(image.getWidth()).isEqualTo(16);
        mvc.perform(get("/api/v1/users/me/profile").cookie(login(1001))).andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(url));
        mvc.perform(get(url).cookie(login(1002))).andExpect(status().isOk());
        String replacement = savedUrl(upload(session, png()));
        assertThat(replacement).isNotEqualTo(url);
        mvc.perform(get(url).cookie(session)).andExpect(status().isNotFound());
        mvc.perform(get(replacement).cookie(session)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_avatar WHERE user_id=1001", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT avatar_url FROM app_user WHERE id=1002", String.class)).isNull();
        assertThat(jdbc.queryForMap("SELECT * FROM membership_entitlement WHERE user_id=1001")).isEqualTo(membershipBefore);
        assertThat(jdbc.queryForMap("SELECT display_name,campus,status FROM app_user WHERE id=1001")).isEqualTo(userBefore);
    }

    @Test
    void rejectsForgeryAndFailedUploadsKeepThePreviousImage() throws Exception {
        Cookie session = login(1001);
        String original = savedUrl(upload(session, png()));
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").file(png()).param("userId", "1002")
                .cookie(session).header("X-CSRF-TOKEN", token(session))).andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").file(png()).file(png())
                .cookie(session).header("X-CSRF-TOKEN", token(session))).andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").file(png())
                .file(new MockMultipartFile("administrator", "true", "text/plain", new byte[]{1}))
                .cookie(session).header("X-CSRF-TOKEN", token(session))).andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/1002/avatar").file(png())
                .cookie(session).header("X-CSRF-TOKEN", token(session))).andExpect(status().isMethodNotAllowed());
        upload(session, new MockMultipartFile("file", "fake.png", "image/png", "<svg/>".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_AVATAR"));
        upload(session, new MockMultipartFile("file", "huge.png", "image/png", new byte[2097153]))
                .andExpect(status().is(413)).andExpect(jsonPath("$.code").value("AVATAR_TOO_LARGE"));
        mvc.perform(get(original).cookie(session)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT avatar_url FROM app_user WHERE id=1001", String.class)).isEqualTo(original);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_avatar WHERE user_id=1002", Integer.class)).isZero();
    }

    @Test
    void rollsBackImageAndProfileUrlTogether() throws Exception {
        Cookie session = login(1001);
        String original = savedUrl(upload(session, png()));
        var before = jdbc.queryForMap("SELECT * FROM user_avatar WHERE user_id=1001");
        byte[] png = png().getBytes();
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            avatars.save(1001, png);
            throw new IllegalStateException("injected failure before commit");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT avatar_url FROM app_user WHERE id=1001", String.class)).isEqualTo(original);
        var after = jdbc.queryForMap("SELECT * FROM user_avatar WHERE user_id=1001");
        assertThat(after.get("version")).isEqualTo(before.get("version"));
        assertThat((byte[]) after.get("image")).containsExactly((byte[]) before.get("image"));
    }

    @Test
    void protectsReadsAndWritesAndRechecksRestriction() throws Exception {
        Cookie anonymous = anonymous();
        upload(anonymous, png()).andExpect(status().isUnauthorized());
        Cookie session = login(1001);
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").file(png()).cookie(session))
                .andExpect(status().isForbidden());
        String url = savedUrl(upload(session, png()));
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        Cookie other = login(1002);
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1001");
        upload(session, png()).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        mvc.perform(get(url).cookie(session)).andExpect(status().isForbidden());
        mvc.perform(get(url).cookie(other)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/logout").cookie(other).header("X-CSRF-TOKEN", token(other))).andExpect(status().isNoContent());
        mvc.perform(get(url).cookie(other)).andExpect(status().isUnauthorized());
    }

    @Test
    void validatesAvatarReferencesAndMissingMultipartFile() throws Exception {
        Cookie session = login(1001);
        for (String path : new String[]{"/api/v1/users/1001/avatar", "/api/v1/users/0/avatar?v=" + UUID.randomUUID(),
                "/api/v1/users/1001/avatar?v=../../etc/passwd"}) {
            mvc.perform(get(path).cookie(session)).andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/v1/users/1001/avatar?v=" + UUID.randomUUID()).cookie(session)).andExpect(status().isNotFound());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").cookie(session)
                .header("X-CSRF-TOKEN", token(session))).andExpect(status().isBadRequest());
    }

    @Test
    void realHttpMultipartEnforcesContainerLimitsAndDoesNotChangeStoredAvatar() throws Exception {
        Cookie session = login(1001);
        String url = savedUrl(upload(session, png()));
        try (var client = HttpClient.newHttpClient()) {
            for (int size : new int[]{2097153, 4 * 1024 * 1024}) {
                byte[] bytes = new byte[size];
                var body = new ByteArrayOutputStream();
                body.write("--avatar-test\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\nContent-Type: image/png\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                body.write(bytes);
                body.write("\r\n--avatar-test--\r\n".getBytes(StandardCharsets.US_ASCII));
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/users/me/avatar"))
                        .header("Cookie", "SESSION=" + session.getValue()).header("X-CSRF-TOKEN", token(session))
                        .header("Content-Type", "multipart/form-data; boundary=avatar-test")
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
                var response = client.send(request, HttpResponse.BodyHandlers.ofString());
                assertThat(response.statusCode()).isEqualTo(413);
                assertThat(json.readTree(response.body()).get("code").asString()).isEqualTo("AVATAR_TOO_LARGE");
            }
        }
        mvc.perform(get(url).cookie(session)).andExpect(status().isOk());
    }

    private MockMultipartFile png() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16, 24, BufferedImage.TYPE_INT_RGB), "png", output);
        return new MockMultipartFile("file", "avatar.png", "image/png", output.toByteArray());
    }

    private ResultActions upload(Cookie session, MockMultipartFile file) throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").file(file)
                .cookie(session).header("X-CSRF-TOKEN", token(session)));
    }

    private String savedUrl(ResultActions result) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("avatarUrl").asString();
    }

    private String token(Cookie session) throws Exception {
        return json.readTree(mvc.perform(get("/api/v1/auth/csrf").cookie(session)).andReturn().getResponse().getContentAsString()).get("token").asString();
    }

    private Cookie anonymous() throws Exception {
        return mvc.perform(get("/api/v1/auth/csrf")).andReturn().getResponse().getCookie("SESSION");
    }

    private Cookie login(int id) throws Exception {
        Cookie anonymous = anonymous();
        return mvc.perform(post("/api/v1/dev/session").cookie(anonymous).header("X-CSRF-TOKEN", token(anonymous))
                .contentType("application/json").content(json.writeValueAsString(Map.of("userId", id))))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}
