package vn.union.safety.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.union.safety.SafetyApi;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class RetentionJob {

    private final JdbcTemplate jdbc;
    private final SafetyApi safety;

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Ho_Chi_Minh")
    public void cleanup() {
        List<Map<String, Object>> pending = jdbc.queryForList(
                "select id from users where status = 'PENDING_DELETION' and deletion_requested_at < now() - interval '7 days'");
        for (Map<String, Object> row : pending) {
            safety.hardDelete((UUID) row.get("id"));
        }

        jdbc.update("delete from refresh_tokens where expires_at < now() - interval '30 days' " +
                "or (revoked_at is not null and revoked_at < now() - interval '30 days')");
        jdbc.update("update secret_crushes set status = 'EXPIRED' where status = 'PENDING' and expires_at < now()");
        jdbc.update("delete from secret_crushes where status = 'EXPIRED' and expires_at < now() - interval '90 days'");
        jdbc.update("delete from secret_crushes where status = 'CANCELLED' and created_at < now() - interval '90 days'");
        jdbc.update("delete from notifications where created_at < now() - interval '90 days'");
        jdbc.update("delete from reports where status in ('RESOLVED','DISMISSED') and handled_at < now() - interval '12 months'");
        jdbc.update("delete from admin_audit_log where created_at < now() - interval '12 months'");

        // Clear stale notice if the user became active again after the notice was recorded
        jdbc.update("update users u set inactivity_notice_at = null from profiles p " +
                "where p.user_id = u.id and u.inactivity_notice_at is not null and p.last_active_at >= u.inactivity_notice_at");

        // shortcut: inactivity email notice not wired (no mail provider yet); mark timestamp so the 30-day clock starts
        jdbc.update("update users u set inactivity_notice_at = now() from profiles p " +
                "where p.user_id = u.id and u.status = 'ACTIVE' and u.inactivity_notice_at is null " +
                "and p.last_active_at < now() - interval '12 months'");

        List<Map<String, Object>> inactive = jdbc.queryForList(
                "select u.id from users u left join profiles p on p.user_id = u.id " +
                        "where u.inactivity_notice_at is not null and u.inactivity_notice_at < now() - interval '30 days' " +
                        "and (p.last_active_at is null or (p.last_active_at < u.inactivity_notice_at and p.last_active_at < now() - interval '12 months'))");
        for (Map<String, Object> row : inactive) {
            safety.hardDelete((UUID) row.get("id"));
        }
        log.info("Retention cleanup done: {} pending-deletion, {} inactive removed", pending.size(), inactive.size());
    }
}
