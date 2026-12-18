package vn.union.crush.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.union.notification.NotificationApi;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class CrushScheduler {

    private final JdbcTemplate jdbc;
    private final NotificationApi notifications;

    @Scheduled(cron = "0 0 20 * * *", zone = "Asia/Ho_Chi_Minh")
    public void dailyHint() {
        List<UUID> targets = jdbc.queryForList(
                "select distinct target_user_id from secret_crushes " +
                        "where status = 'PENDING' and expires_at > now() and created_at >= date_trunc('day', now() at time zone 'Asia/Ho_Chi_Minh') at time zone 'Asia/Ho_Chi_Minh'",
                UUID.class);
        for (UUID target : targets) {
            notifications.notify(target, null, "CRUSH_RECEIVED", Map.of());
        }
        log.info("Crush 20:00 digest sent to {} users", targets.size());
    }
}
