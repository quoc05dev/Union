package vn.union.safety.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import vn.union.TestSupport;
import vn.union.admin.internal.AdminService;
import vn.union.chat.internal.ChatService;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.connect.internal.ConnectService;
import vn.union.crush.internal.CrushService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class BlockDeleteTests {

    @Autowired
    SafetyService safety;
    @Autowired
    RetentionJob retention;
    @Autowired
    AdminService adminService;
    @Autowired
    ConnectService connect;
    @Autowired
    ChatService chat;
    @Autowired
    CrushService crush;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void blockHidesEverywhereAndUnmatches() {
        UUID a = TestSupport.user(jdbc, "blockA-" + UUID.randomUUID(), "MALE", false);
        UUID b = TestSupport.user(jdbc, "blockB-" + UUID.randomUUID(), "FEMALE", false);

        assertThat(connect.feed(a, "DATE")).extracting(c -> c.get("user_id")).contains(b);

        ConnectService.MatchResult match = connect.createMatch(a, b, "DATE", "SWIPE");
        safety.block(a, b);

        assertThat(connect.feed(a, "DATE")).extracting(c -> c.get("user_id")).doesNotContain(b);
        assertThat(crush.search(a, null, null, null)).extracting(c -> c.get("user_id")).doesNotContain(b);
        assertThat(chat.conversations(a)).isEmpty();
        assertThatThrownBy(() -> chat.messages(a, match.conversationId(), null, 20))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> chat.send(a, match.conversationId(), UUID.randomUUID(), "hello"))
                .isInstanceOf(AppException.class);
        String status = jdbc.queryForObject("select status from matches where id = ?", String.class, match.matchId());
        assertThat(status).isEqualTo("UNMATCHED");
        assertThatThrownBy(() -> connect.createMatch(a, b, "DATE", "SECRET_CRUSH"))
                .isInstanceOf(AppException.class);
    }

    @Test
    void cleanAccountIsHardDeletedImmediately() throws Exception {
        UUID uid = TestSupport.user(jdbc, "clean-" + UUID.randomUUID(), "OTHER", false);
        safety.deleteAccount(uid);
        Integer count = jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, uid);
        assertThat(count).isZero();
        Integer photos = jdbc.queryForObject("select count(*) from profile_photos where user_id = ?", Integer.class, uid);
        assertThat(photos).isZero();
        String log = Files.readString(Path.of("./target/test-deletions.log"));
        assertThat(log).contains("DELETE " + uid);
    }

    @Test
    void accountWithOpenReportGoesPendingDeletion() {
        UUID reporter = TestSupport.user(jdbc, "reporter-" + UUID.randomUUID(), "MALE", false);
        UUID target = TestSupport.user(jdbc, "target-" + UUID.randomUUID(), "FEMALE", false);
        jdbc.update("insert into refresh_tokens (user_id, family_id, token_hash, expires_at) values (?, ?, ?, now() + interval '30 days')",
                target, UUID.randomUUID(), "hash-" + UUID.randomUUID());

        safety.report(reporter, "USER", target.toString(), "HARASSMENT", "test");
        safety.deleteAccount(target);

        Map<String, Object> row = jdbc.queryForMap("select status, deletion_requested_at from users where id = ?", target);
        assertThat(row.get("status")).isEqualTo("PENDING_DELETION");
        assertThat(row.get("deletion_requested_at")).isNotNull();
        Integer revoked = jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, target);
        assertThat(revoked).isZero();
        Integer reporterLink = jdbc.queryForObject("select count(*) from reports where reporter_id = ?", Integer.class, reporter);
        assertThat(reporterLink).isEqualTo(1);
    }

    @Test
    void banPreventsReloginAndKeepsSub() throws Exception {
        UUID admin = TestSupport.user(jdbc, "admin-" + UUID.randomUUID(), "OTHER", false);
        UUID bad = TestSupport.user(jdbc, "bad-" + UUID.randomUUID(), "OTHER", false);
        String sub = jdbc.queryForObject("select google_sub from users where id = ?", String.class, bad);
        safety.ban(bad, "violation\nUNBAN injected", admin);
        Integer banned = jdbc.queryForObject("select count(*) from banned_accounts where google_sub = ?", Integer.class, sub);
        assertThat(banned).isEqualTo(1);
        Integer gone = jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, bad);
        assertThat(gone).isZero();
        String log = Files.readString(Path.of("./target/test-deletions.log"));
        assertThat(log).contains("BAN " + bad + " " + sub).doesNotContain("DELETE " + bad).doesNotContain("\nUNBAN injected");
    }

    @Test
    void outsiderCannotReportMessageAndActiveUserSurvivesRetentionAndDismissPurgesPending() {
        UUID a = TestSupport.user(jdbc, "mA-" + UUID.randomUUID(), "MALE", false);
        UUID b = TestSupport.user(jdbc, "mB-" + UUID.randomUUID(), "FEMALE", false);
        UUID outsider = TestSupport.user(jdbc, "out-" + UUID.randomUUID(), "MALE", false);
        UUID admin = TestSupport.user(jdbc, "adm-" + UUID.randomUUID(), "OTHER", false);

        ConnectService.MatchResult m = connect.createMatch(a, b, "DATE", "SWIPE");
        Map<String, Object> sent = chat.send(a, m.conversationId(), UUID.randomUUID(), "private msg");
        assertThatThrownBy(() -> safety.report(outsider, "MESSAGE", sent.get("id").toString(), "HARASSMENT", "spy"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        // Active user with old inactivity_notice_at must NOT be deleted by RetentionJob
        jdbc.update("update users set inactivity_notice_at = now() - interval '35 days' where id = ?", a);
        jdbc.update("update profiles set last_active_at = now() where user_id = ?", a);
        retention.cleanup();
        assertThat(jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, a)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select inactivity_notice_at from users where id = ?", Object.class, a)).isNull();

        // Resolving the last open report immediately deletes PENDING_DELETION account
        UUID repId = safety.report(b, "USER", a.toString(), "SPAM", "check");
        safety.deleteAccount(a);
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, a)).isEqualTo("PENDING_DELETION");
        adminService.resolve(admin, repId, true, "DISMISSED", null);
        assertThat(jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, a)).isZero();
    }
}
