package vn.union.admin.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminPermissionTests {

    @Autowired
    MockMvc mvc;
    @Autowired
    vn.union.auth.internal.AuthService auth;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    StringRedisTemplate redis;
    @Autowired
    jakarta.persistence.EntityManager em;

    @BeforeEach
    void clearAuthRateLimit() {
        Set<String> keys = redis.keys("rl:ip:auth:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private String token(String sub, String devRole) {
        String token = auth.login(null, sub, sub + "@test.union.vn", true, "2026-12", null, devRole)
                .tokens().accessToken();
        em.flush();
        return token;
    }

    private UUID uid(String sub) {
        return jdbc.queryForObject("select id from users where google_sub = ?", UUID.class, sub);
    }

    private String moderator(String sub, String... permissions) {
        String token = token(sub, "MODERATOR");
        for (String p : permissions) {
            jdbc.update("insert into moderator_permissions (user_id, permission) values (?, ?)", uid(sub), p);
        }
        return token;
    }

    private UUID pendingPost(UUID author) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into posts (id, author_id, school_id, type, content, status) values (?, ?, 1, 'QUESTION', 'Bài chờ duyệt', 'PENDING')",
                id, author);
        return id;
    }

    @Test
    void regularUserGets403Everywhere() throws Exception {
        String t = token("perm-user-" + UUID.randomUUID(), null);
        for (String path : new String[]{"/admin/reports", "/admin/users", "/admin/stats", "/admin/posts", "/admin/audit-logs", "/admin/bans", "/admin/moderators"}) {
            mvc.perform(get(path).header("Authorization", "Bearer " + t))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void moderatorPostReviewOnlyCanApproveButNotReportsOrSuspend() throws Exception {
        String authorSub = "perm-author2-" + UUID.randomUUID();
        token(authorSub, null);
        UUID postId = pendingPost(uid(authorSub));
        String modSub = "perm-mod1-" + UUID.randomUUID();
        String t = moderator(modSub, "POST_REVIEW");

        mvc.perform(post("/admin/posts/{id}/approve", postId).header("Authorization", "Bearer " + t))
                .andExpect(status().isOk());
        String guest = mvc.perform(get("/posts")).andReturn().getResponse().getContentAsString();
        assertThat(guest).contains(postId.toString());

        mvc.perform(get("/admin/reports").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
        String victimSub = "perm-victim-" + UUID.randomUUID();
        token(victimSub, null);
        mvc.perform(post("/admin/users/{id}/suspend", uid(victimSub)).header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"days\":3}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void revokingPermissionTakesEffectImmediately() throws Exception {
        String modSub = "perm-mod2-" + UUID.randomUUID();
        String t = moderator(modSub, "REPORT_HANDLE");
        mvc.perform(get("/admin/reports").header("Authorization", "Bearer " + t)).andExpect(status().isOk());

        String adminToken = token("perm-admin-" + UUID.randomUUID(), "ADMIN");
        mvc.perform(put("/admin/users/{id}/role", uid(modSub)).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MODERATOR\",\"permissions\":[],\"reason\":\"thu quyền\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/admin/reports").header("Authorization", "Bearer " + t)).andExpect(status().isForbidden());
    }

    @Test
    void moderatorCannotTouchStaffOrSelfOrExceedSevenDaysOrBan() throws Exception {
        String modSub = "perm-mod3-" + UUID.randomUUID();
        String t = moderator(modSub, "USER_SUSPEND");
        String mod2Sub = "perm-mod4-" + UUID.randomUUID();
        moderator(mod2Sub, "USER_SUSPEND");
        String adminSub = "perm-admin2-" + UUID.randomUUID();
        token(adminSub, "ADMIN");

        mvc.perform(post("/admin/users/{id}/suspend", uid(mod2Sub)).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"days\":3}")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/{id}/suspend", uid(adminSub)).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"days\":3}")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/{id}/suspend", uid(modSub)).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"days\":3}")).andExpect(status().isForbidden());

        String victimSub = "perm-victim2-" + UUID.randomUUID();
        token(victimSub, null);
        mvc.perform(post("/admin/users/{id}/suspend", uid(victimSub)).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"days\":30}")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/{id}/suspend", uid(victimSub)).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"days\":7}")).andExpect(status().isOk());

        mvc.perform(post("/admin/users/{id}/ban", uid(victimSub)).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"test\"}")).andExpect(status().isForbidden());
    }

    @Test
    void moderatorCannotHandleOwnReport() throws Exception {
        String modSub = "perm-mod5-" + UUID.randomUUID();
        String t = moderator(modSub, "REPORT_HANDLE");
        String otherSub = "perm-other-" + UUID.randomUUID();
        token(otherSub, null);
        UUID reportId = UUID.randomUUID();
        jdbc.update("insert into reports (id, reporter_id, target_type, target_id, target_user_id, reason) " +
                "values (?, ?, 'USER', ?, ?, 'SPAM')", reportId, uid(modSub), uid(otherSub).toString(), uid(otherSub));

        mvc.perform(get("/admin/reports/{id}", reportId).header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
    }

    @Test
    void dismissClearsEvidenceAndThrottleAndWritesAudit() throws Exception {
        String adminToken = token("perm-admin3-" + UUID.randomUUID(), "ADMIN");
        String targetSub = "perm-target-" + UUID.randomUUID();
        token(targetSub, null);
        jdbc.update("insert into reports (reporter_id, target_type, target_id, target_user_id, reason, evidence_snapshot) " +
                "values (null, 'USER', ?, ?, 'SPAM', '{\"a\":1}'::jsonb)", uid(targetSub).toString(), uid(targetSub));
        UUID reportId = jdbc.queryForObject("select id from reports where target_user_id = ?", UUID.class, uid(targetSub));
        redis.opsForValue().set("throttle:reported:" + uid(targetSub), "1");

        mvc.perform(post("/admin/reports/{id}/resolve", reportId).header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"dismissed\":true,\"action\":\"DISMISSED\",\"reason\":\"không vi phạm\"}"))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select evidence_snapshot from reports where id = ?", Object.class, reportId)).isNull();
        assertThat(redis.hasKey("throttle:reported:" + uid(targetSub))).isFalse();
        Integer auditRows = jdbc.queryForObject(
                "select count(*) from admin_audit_log where action = 'RESOLVE_REPORT' and target_id = ?", Integer.class, reportId.toString());
        assertThat(auditRows).isEqualTo(1);
        String reason = jdbc.queryForObject(
                "select reason from admin_audit_log where action = 'RESOLVE_REPORT' and target_id = ?", String.class, reportId.toString());
        assertThat(reason).contains("không vi phạm");
    }

    @Test
    void resolvingLastReportHardDeletesPendingDeletionUser() throws Exception {
        String adminToken = token("perm-admin4-" + UUID.randomUUID(), "ADMIN");
        String targetSub = "perm-pending-" + UUID.randomUUID();
        token(targetSub, null);
        UUID targetId = uid(targetSub);
        jdbc.update("update users set status = 'PENDING_DELETION', deletion_requested_at = now() where id = ?", targetId);
        UUID reportId = UUID.randomUUID();
        jdbc.update("insert into reports (id, reporter_id, target_type, target_id, target_user_id, reason) " +
                "values (?, null, 'USER', ?, ?, 'HARASSMENT')", reportId, targetId.toString(), targetId);

        mvc.perform(post("/admin/reports/{id}/resolve", reportId).header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"dismissed\":false,\"action\":\"WARN\",\"reason\":\"nhắc nhở\"}"))
                .andExpect(status().isOk());
        Integer left = jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, targetId);
        assertThat(left).isZero();
    }

    @Test
    void rejectPendingPostKeepsItOffFeed() throws Exception {
        String authorSub = "perm-author3-" + UUID.randomUUID();
        token(authorSub, null);
        UUID postId = pendingPost(uid(authorSub));
        String modSub = "perm-mod6-" + UUID.randomUUID();
        String t = moderator(modSub, "POST_REVIEW");
        mvc.perform(post("/admin/posts/{id}/reject", postId).header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"spam\"}")).andExpect(status().isOk());
        String guest = mvc.perform(get("/posts")).andReturn().getResponse().getContentAsString();
        assertThat(guest).doesNotContain(postId.toString());
    }

    @Test
    void devLoginAdminCheckUpgradesExistingUser() throws Exception {
        String sub = "perm-upgrade-" + UUID.randomUUID();
        token(sub, null);
        String adminToken = token(sub, "ADMIN");
        mvc.perform(get("/admin/reports").header("Authorization", "Bearer " + adminToken)).andExpect(status().isOk());
    }

    @Test
    void adminLoginEndpointOnlyIssuesAdminSessions() throws Exception {
        String sub = "perm-admlogin-" + UUID.randomUUID();
        token(sub, null);

        mvc.perform(post("/auth/loginadmin").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"googleSub\":\"" + sub + "\",\"email\":\"" + sub + "@test.union.vn\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/auth/loginadmin").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"googleSub\":\"" + sub + "\",\"email\":\"" + sub + "@test.union.vn\",\"devRole\":\"ADMIN\"}"))
                .andExpect(status().isOk());
    }
}
