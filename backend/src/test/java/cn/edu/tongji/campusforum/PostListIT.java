package cn.edu.tongji.campusforum;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PostListIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired SqlSession sql;
    private Cookie session;

    @BeforeEach
    void login() throws Exception {
        var csrf = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        session = mvc.perform(post("/api/v1/dev/session").cookie(csrf.getCookie("SESSION"))
                .header("X-CSRF-TOKEN", json.readTree(csrf.getContentAsString()).get("token").asString())
                .contentType("application/json").content("{\"userId\":1001}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }

    @AfterEach
    void logout() throws Exception {
        if (session == null) return;
        var csrf = mvc.perform(get("/api/v1/auth/csrf").cookie(session)).andReturn().getResponse();
        mvc.perform(post("/api/v1/auth/logout").cookie(session)
                .header("X-CSRF-TOKEN", json.readTree(csrf.getContentAsString()).get("token").asString()))
                .andExpect(status().isNoContent());
    }

    private MockHttpServletRequestBuilder posts() {
        return get("/api/v1/posts").cookie(session);
    }

    private MockHttpServletRequestBuilder comments(long postId) {
        return get("/api/v1/posts/{postId}/comments", postId).cookie(session);
    }

    @BeforeEach
    void prepareBoards() {
        // Keep the dev examples intact after rollback, including when an assertion fails.
        jdbc.update("UPDATE forum_post SET visibility = 'HIDDEN' WHERE id BETWEEN 1 AND 6");
        jdbc.update("""
                INSERT INTO forum_board (id, code, name, description, enabled) VALUES
                    (91, 'test-x', '板块甲', '', true), (92, 'test-y', '板块乙', '', true),
                    (93, 'test-z', '停用板块', '', false), (94, 'test-empty', '空板块', '', true)
                """);
        jdbc.update("""
                INSERT INTO forum_post (id, board_id, author_id, campus, title, body, visibility,
                        comments_enabled, created_at, updated_at) VALUES
                  (101,91,1001,'SIPING','课程组队','同济', 'VISIBLE',true,'2026-11-30 08:00:00.123','2026-11-30 08:00:00.123'),
                  (102,91,1002,'JIADING','课程设计','组队 %_!', 'VISIBLE',false,'2026-11-30 08:00:00.123','2026-12-01 10:00:00.456'),
                  (103,91,1001,'JIADING','旧帖','组队 XYZ!', 'VISIBLE',true,'2026-11-29 08:00:00','2026-12-02 10:00:00'),
                  (104,91,1001,'JIADING','隐藏','组队 %_!', 'HIDDEN',true,'2026-12-01 08:00:00','2026-12-01 08:00:00'),
                  (105,91,1001,'JIADING','删除','组队 %_!', 'DELETED',true,'2026-12-01 08:00:00','2026-12-01 08:00:00'),
                  (106,92,1001,'JIADING','其他','组队 %_!', 'VISIBLE',true,'2026-11-28 08:00:00','2026-11-28 08:00:00'),
                  (107,93,1001,'JIADING','停用','组队 %_!', 'VISIBLE',true,'2026-12-01 08:00:00','2026-12-01 08:00:00')
                """);
    }

    @Test
    void readsOnlyPublicCommentsInStableOrderEvenWhenCommentingIsClosed() throws Exception {
        jdbc.update("""
                INSERT INTO forum_comment (id,post_id,author_id,body,visibility,created_at,updated_at) VALUES
                  (201,102,1002,'后发','VISIBLE','2026-12-01 10:00:00',UTC_TIMESTAMP(3)),
                  (202,102,1001,'隐藏','HIDDEN','2026-12-01 08:00:00',UTC_TIMESTAMP(3)),
                  (203,102,1001,'删除','DELETED','2026-12-01 08:00:00',UTC_TIMESTAMP(3)),
                  (204,102,1001,'<b>先发</b>😀','VISIBLE','2026-12-01 09:00:00.123',UTC_TIMESTAMP(3)),
                  (205,102,1002,'同一时间','VISIBLE','2026-12-01 09:00:00.123',UTC_TIMESTAMP(3)),
                  (206,101,1001,'另一帖','VISIBLE','2026-12-01 08:00:00',UTC_TIMESTAMP(3))
                """);
        jdbc.update("UPDATE app_user SET display_name='乙同学',status='RESTRICTED',campus='HUXI' WHERE id=1002");
        jdbc.update("INSERT INTO membership_entitlement VALUES (1002, '2099-01-01', NULL, UTC_TIMESTAMP(3))");
        mvc.perform(get("/api/v1/posts/102").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.commentCount").value(3))
                .andExpect(jsonPath("$.permissions.canComment").value(false))
                .andExpect(jsonPath("$.permissions.canChatWithAuthor").value(false));
        mvc.perform(comments(102)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items[*].id").value(contains(204, 205, 201)))
                .andExpect(jsonPath("$.items[0].postId").value(102))
                .andExpect(jsonPath("$.items[0].body").value("<b>先发</b>😀"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-01T09:00:00.123Z"))
                .andExpect(jsonPath("$.items[0].author.id").value(1001))
                .andExpect(jsonPath("$.items[0].author.membership.goldName").value(false))
                .andExpect(jsonPath("$.items[0].canDelete").value(true))
                .andExpect(jsonPath("$.items[0].canReport").value(false))
                .andExpect(jsonPath("$.items[1].author.displayName").value("乙同学"))
                .andExpect(jsonPath("$.items[1].author.campus").value("HUXI"))
                .andExpect(jsonPath("$.items[1].author.membership.goldName").value(true))
                .andExpect(jsonPath("$.items[1].author.status").doesNotExist())
                .andExpect(jsonPath("$.items[1].visibility").doesNotExist())
                .andExpect(jsonPath("$.items[1].canDelete").value(false))
                .andExpect(jsonPath("$.items[1].canReport").value(true));
        mvc.perform(comments(102).param("page", "2").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1)).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].id").value(contains(205)));
        mvc.perform(comments(102).param("page", "9007199254740991").param("size", "100"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(comments(103)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void commentsNeverRevealContentOrCountsForUnavailableParents() throws Exception {
        jdbc.update("""
                INSERT INTO forum_comment (post_id,author_id,body,created_at,updated_at)
                SELECT id,1001,'不可见',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3)
                FROM forum_post WHERE id IN (104,105,107)
                """);
        for (int id : new int[]{104, 105, 107, 999999}) {
            mvc.perform(comments(id)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                    .andExpect(jsonPath("$.items").doesNotExist()).andExpect(jsonPath("$.total").doesNotExist());
        }
    }

    @Test
    void rejectsInvalidCommentPagingAndPostIds() throws Exception {
        for (String query : new String[]{"page=0", "page=abc", "page=9007199254740992", "page=1&page=2",
                "size=", "size=0", "size=101", "size=1.5", "size=1&size=1"}) {
            mvc.perform(get("/api/v1/posts/101/comments?" + query).cookie(session))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        for (String id : new String[]{"0", "-1", "abc", "9007199254740992"}) {
            mvc.perform(get("/api/v1/posts/{postId}/comments", id).cookie(session))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void commentsRequireAnActiveAccountOnEveryPage() throws Exception {
        mvc.perform(get("/api/v1/posts/101/comments")).andExpect(status().isUnauthorized());
        mvc.perform(comments(101)).andExpect(status().isOk());
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1001");
        sql.clearCache();
        mvc.perform(comments(101).param("page", "2")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
    }

    @Test
    void returnsOnlyPublicSummariesWithCurrentProfilesAndVisibleCommentCounts() throws Exception {
        for (String state : new String[]{"VISIBLE", "HIDDEN", "DELETED"}) {
            jdbc.update("""
                    INSERT INTO forum_comment (post_id, author_id, body, visibility, created_at, updated_at)
                    VALUES (102, 1001, '回复', ?, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3))
                    """, state);
        }
        jdbc.update("UPDATE app_user SET status='RESTRICTED', campus='HUXI', display_name='同学乙' WHERE id=1002");
        jdbc.update("INSERT INTO membership_entitlement VALUES (1002, '2099-01-01', NULL, UTC_TIMESTAMP(3))");
        jdbc.update("UPDATE forum_post SET body = ? WHERE id=102", "😀".repeat(200) + "余下正文");
        mvc.perform(posts().param("boardId", "91"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].id").value(contains(102, 101, 103)))
                .andExpect(jsonPath("$.items[0].boardId").value(91))
                .andExpect(jsonPath("$.items[0].campus").value("JIADING"))
                .andExpect(jsonPath("$.items[0].title").value("课程设计"))
                .andExpect(jsonPath("$.items[0].excerpt").value("😀".repeat(200)))
                .andExpect(jsonPath("$.items[0].body").doesNotExist())
                .andExpect(jsonPath("$.items[0].author.displayName").value("同学乙"))
                .andExpect(jsonPath("$.items[0].author.campus").value("HUXI"))
                .andExpect(jsonPath("$.items[0].author.status").doesNotExist())
                .andExpect(jsonPath("$.items[0].author.membership.goldName").value(true))
                .andExpect(jsonPath("$.items[1].author.membership.active").value(false))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-11-30T08:00:00.123Z"))
                .andExpect(jsonPath("$.items[0].updatedAt").value("2026-12-01T10:00:00.456Z"))
                .andExpect(jsonPath("$.items[0].commentCount").value(1))
                .andExpect(jsonPath("$.items[0].commentsEnabled").value(false))
                .andExpect(jsonPath("$.items[1].commentCount").value(0));
    }

    @Test
    void pagesAcrossEqualTimestampsAndExcludesDisabledBoardsFromAllResults() throws Exception {
        mvc.perform(posts().param("size", "100"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[*].id").value(contains(102, 101, 103, 106)));
        mvc.perform(posts().param("boardId", "91").param("page", "2").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1)).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].id").value(contains(101)));
        mvc.perform(posts().param("boardId", "91").param("page", "9007199254740991"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(posts().param("boardId", "94"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void intersectsOptionalFiltersAndTreatsLikeMetacharactersLiterally() throws Exception {
        mvc.perform(posts().param("boardId", "91").param("keyword", " 组队 "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3));
        mvc.perform(posts().param("boardId", "91").param("campus", "JIADING")
                .param("keyword", "%_!"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].id").value(contains(102)));
        mvc.perform(posts().param("campus", "SIPING").param("keyword", "设计"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void searchesTitlesAndFullBodiesAcrossEnabledBoardsBeforePaging() throws Exception {
        jdbc.update("UPDATE forum_post SET title='组队课程设计', body='选题' WHERE id=102");
        jdbc.update("UPDATE forum_post SET body=? WHERE id=103", "😀".repeat(200) + "组队");
        jdbc.update("UPDATE app_user SET campus='SIPING' WHERE id=1002");
        // 101 is in another campus. 104, 105 and 107 match but are not visible.
        mvc.perform(posts().param("keyword", "　组队 ").param("campus", "JIADING").param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].id").value(contains(102, 103)))
                .andExpect(jsonPath("$.items[1].excerpt").value("😀".repeat(200)))
                .andExpect(jsonPath("$.items[1].body").doesNotExist());
        mvc.perform(posts().param("keyword", "组队").param("campus", "JIADING")
                .param("size", "2").param("page", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].id").value(contains(106)));
        mvc.perform(posts().param("campus", "JIADING").param("boardId", "91"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].id").value(contains(102, 103)));
    }

    @Test
    void matchesLiteralPunctuationButNotSimilarTextOrComments() throws Exception {
        String phrase = "预算!50%_A+B&C\\😀";
        jdbc.update("UPDATE forum_post SET title=? WHERE id=102", phrase);
        jdbc.update("UPDATE forum_post SET body=? WHERE id=103", "预算!500XA+B&C\\😀");
        jdbc.update("""
                INSERT INTO forum_comment (post_id,author_id,body,created_at,updated_at)
                VALUES (101,1001,?,UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))
                """, phrase);
        mvc.perform(posts().param("keyword", phrase))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].id").value(contains(102)));
        mvc.perform(posts().param("keyword", phrase).param("campus", "SIPING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void neverWidensInvalidSearchFiltersToAnUnfilteredList() throws Exception {
        for (String keyword : new String[]{"", " \uFEFF　", "😀".repeat(101)}) {
            mvc.perform(posts().param("keyword", keyword).param("campus", "JIADING"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        for (var request : new MockHttpServletRequestBuilder[]{
                posts().param("keyword", "组队", "课程"), posts().param("campus", "SIPING", "JIADING"),
                posts().param("campus", "").param("keyword", "组队")}) {
            mvc.perform(request).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        mvc.perform(posts().param("keyword", "组队").param("boardId", "93"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void searchRequiresAnActiveSessionEvenForLaterPages() throws Exception {
        mvc.perform(get("/api/v1/posts").param("keyword", "组队")).andExpect(status().isUnauthorized());
        mvc.perform(posts().param("keyword", "组队").param("size", "1")).andExpect(status().isOk());
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1001");
        sql.clearCache();
        mvc.perform(posts().param("keyword", "组队").param("page", "2").param("size", "1"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"))
                .andExpect(jsonPath("$.items").doesNotExist()).andExpect(jsonPath("$.total").doesNotExist());
    }

    @Test
    void distinguishesMissingOrDisabledBoardsFromBadRequests() throws Exception {
        for (String id : new String[]{"93", "999999"}) {
            mvc.perform(posts().param("boardId", id))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
        for (String query : new String[]{"page=0", "size=101", "boardId=abc", "campus=1", "keyword="}) {
            mvc.perform(get("/api/v1/posts?" + query).cookie(session))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

}
