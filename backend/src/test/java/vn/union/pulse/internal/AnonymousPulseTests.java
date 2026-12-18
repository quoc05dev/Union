package vn.union.pulse.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.union.TestSupport;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AnonymousPulseTests {

    @Autowired
    PulseService pulse;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MockMvc mvc;

    private UUID post(UUID author, String type, boolean anonymous, String content) {
        jdbc.update("update users set created_at = now() - interval '10 days' where id = ?", author);
        Map<String, Object> created = pulse.createPost(author, new PulseService.PostRequest(type, content, anonymous, "MK",
                "Thư viện MK", java.time.Instant.now(), null));
        if (!"PUBLISHED".equals(created.get("status"))) {
            throw new IllegalStateException("Expected PUBLISHED but got " + created.get("status"));
        }
        return (UUID) created.get("id");
    }

    @Test
    void guestSeesNoContentOfAnonymousPost() throws Exception {
        UUID author = TestSupport.user(jdbc, "anon-" + UUID.randomUUID(), "FEMALE", false);
        UUID postId = post(author, "CONFESSION", true, "Nội dung bí mật không được lộ");

        String json = mvc.perform(get("/posts/" + postId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andReturn().getResponse().getContentAsString();

        assertThat(json).doesNotContain("Nội dung bí mật");
        assertThat(json).doesNotContain("authorId");
        assertThat(json).doesNotContain(author.toString());
        assertThat(json).doesNotContain("locationTag");
        assertThat(json).doesNotContain("seenAt");
        assertThat(json).doesNotContain("media");
        assertThat(json).doesNotContain("content");
    }

    @Test
    void guestSeesTruncatedPublicPostOnly() throws Exception {
        UUID author = TestSupport.user(jdbc, "pub-" + UUID.randomUUID(), "MALE", false);
        String longContent = "A".repeat(300);
        UUID postId = post(author, "QUESTION", false, longContent);

        String json = mvc.perform(get("/posts/" + postId)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(json).contains("A".repeat(140) + "…");
        assertThat(json).doesNotContain("A".repeat(141));
    }

    @Test
    void loggedInNeverSeesAnonymousAuthorId() {
        UUID author = TestSupport.user(jdbc, "auth-anon-" + UUID.randomUUID(), "FEMALE", false);
        UUID viewer = TestSupport.user(jdbc, "auth-view-" + UUID.randomUUID(), "MALE", false);
        UUID postId = post(author, "CONFESSION", true, "Bí mật");

        Map<String, Object> view = pulse.getPost(viewer, postId);
        assertThat(view).doesNotContainKey("authorId");
        assertThat(view.get("authorDisplay")).isEqualTo("Ẩn danh");

        pulse.addComment(viewer, postId, "Bình luận ẩn danh", true, null);
        List<Map<String, Object>> comments = pulse.comments(author, postId);
        assertThat(comments).allSatisfy(c -> {
            if (Boolean.TRUE.equals(c.get("anonymous"))) {
                assertThat(c).doesNotContainKey("authorId");
            }
        });
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void anonymousCommentNotificationHasNoActor() throws Exception {
        UUID author = TestSupport.user(jdbc, "notif-" + UUID.randomUUID(), "FEMALE", false);
        UUID viewer = TestSupport.user(jdbc, "notifv-" + UUID.randomUUID(), "MALE", false);
        try {
            UUID postId = post(author, "CONFESSION", true, "Bí mật");
            pulse.addComment(viewer, postId, "Bình luận ẩn danh", true, null);
            List<Map<String, Object>> notifs = List.of();
            for (int i = 0; i < 40 && notifs.isEmpty(); i++) {
                Thread.sleep(100);
                notifs = jdbc.queryForList(
                        "select actor_user_id, payload::text as payload from notifications where user_id = ? and type = 'POST_COMMENT'", author);
            }
            assertThat(notifs).isNotEmpty();
            assertThat(notifs).allSatisfy(n -> {
                assertThat(n.get("actor_user_id")).isNull();
                assertThat((String) n.get("payload")).doesNotContain(viewer.toString());
            });
        } finally {
            jdbc.update("delete from users where id in (?, ?)", author, viewer);
        }
    }
}
