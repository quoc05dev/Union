package vn.union.safety.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.util.PGobject;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.media.MediaApi;
import vn.union.safety.AccountClosedEvent;
import vn.union.safety.SafetyApi;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SafetyService implements SafetyApi {

    private static final Set<String> REASONS = Set.of(
            "FAKE", "HARASSMENT", "SEXUAL", "SPAM", "SCAM", "UNDERAGE", "OTHER");
    private static final String REPORT_SUMMARY_COLS =
            "id, reporter_id, target_type, target_id, reason, detail, status, action_taken, handled_by, handled_at, created_at";

    private final JdbcTemplate jdbc;
    private final MediaApi media;
    private final ApplicationEventPublisher events;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final DeletionsLog deletionsLog;

    @Override
    public boolean blockedBetween(UUID a, UUID b) {
        if (a == null || b == null) {
            return false;
        }
        Integer n = jdbc.queryForObject(
                "select count(*) from blocks where (blocker_id = ? and blocked_id = ?) or (blocker_id = ? and blocked_id = ?)",
                Integer.class, a, b, b, a);
        return n != null && n > 0;
    }

    @Override
    @Transactional
    public void block(UUID me, UUID target) {
        if (target == null || me.equals(target)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Cannot block yourself");
        }
        jdbc.update("insert into blocks (blocker_id, blocked_id) values (?, ?) on conflict do nothing", me, target);
        jdbc.update("update matches set status = 'UNMATCHED', unmatched_by = ? " +
                        "where status = 'ACTIVE' and ((user_a = ? and user_b = ?) or (user_a = ? and user_b = ?))",
                me, me, target, target, me);
        for (UUID uid : List.of(me, target)) {
            for (String mode : List.of("DATE", "BFF", "STUDY")) {
                try {
                    redis.delete("feed:candidates:" + uid + ":" + mode);
                } catch (Exception e) {
                    log.warn("Feed cache evict failed for {}", uid);
                }
            }
        }
    }

    @Override
    @Transactional
    public void unblock(UUID me, UUID target) {
        jdbc.update("delete from blocks where blocker_id = ? and blocked_id = ?", me, target);
    }

    @Override
    @Transactional
    public UUID report(UUID reporter, String targetType, String targetId, String reason, String detail) {
        if (reason == null || !REASONS.contains(reason)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid report reason");
        }
        UUID targetUserId = resolveAndAuthorizeTarget(reporter, targetType, targetId);
        if (reporter.equals(targetUserId)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Cannot report yourself");
        }
        Map<String, Object> evidence = snapshot(targetType, targetId);
        UUID id = UUID.randomUUID();
        try {
            PGobject json = new PGobject();
            json.setType("jsonb");
            json.setValue(mapper.writeValueAsString(evidence));
            jdbc.update("insert into reports (id, reporter_id, target_type, target_id, target_user_id, reason, detail, evidence_snapshot) " +
                    "values (?, ?, ?, ?, ?, ?, ?, ?)", id, reporter, targetType, targetId, targetUserId, reason, detail, json);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }

        boolean eligible = Boolean.TRUE.equals(jdbc.queryForObject(
                "select u.created_at < now() - interval '3 days' or coalesce(p.is_verified, false) " +
                        "from users u left join profiles p on p.user_id = u.id where u.id = ?",
                Boolean.class, reporter));
        if (eligible && targetUserId != null) {
            Integer count = jdbc.queryForObject(
                    "select count(distinct r.reporter_id) from reports r join users u on u.id = r.reporter_id " +
                            "left join profiles p on p.user_id = r.reporter_id " +
                            "where r.target_type = ? and r.target_id = ? and r.status = 'OPEN' " +
                            "and (u.created_at < now() - interval '3 days' or p.is_verified = true)",
                    Integer.class, targetType, targetId);
            if (count != null && count >= 3) {
                if ("POST".equals(targetType) || "COMMENT".equals(targetType)) {
                    hideContent(targetType, targetId);
                } else {
                    try {
                        redis.opsForValue().set("throttle:reported:" + targetUserId, "1", Duration.ofHours(24));
                    } catch (Exception e) {
                        log.warn("Throttle flag set failed for {}", targetUserId);
                    }
                }
            }
        }
        return id;
    }

    private UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (Exception e) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid target ID");
        }
    }

    private long parseLong(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (Exception e) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid message ID");
        }
    }

    private UUID resolveAndAuthorizeTarget(UUID reporter, String targetType, String targetId) {
        if (targetType == null || targetId == null) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Missing target");
        }
        return switch (targetType) {
            case "USER" -> {
                UUID uid = parseUuid(targetId);
                List<UUID> rows = jdbc.queryForList("select id from users where id = ?", UUID.class, uid);
                if (rows.isEmpty()) {
                    throw AppException.of(ErrorCode.NOT_FOUND, "Report target not found");
                }
                yield uid;
            }
            case "POST" -> queryTargetOwner("select author_id from posts where id = ?", parseUuid(targetId));
            case "COMMENT" -> queryTargetOwner("select author_id from comments where id = ?", parseUuid(targetId));
            case "PHOTO" -> queryTargetOwner("select user_id from profile_photos where id = ?", parseUuid(targetId));
            case "MESSAGE" -> {
                long msgId = parseLong(targetId);
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "select conversation_id, sender_id from messages where id = ?", msgId);
                if (rows.isEmpty()) {
                    throw AppException.of(ErrorCode.NOT_FOUND, "Report target not found");
                }
                UUID convId = (UUID) rows.get(0).get("conversation_id");
                Boolean member = jdbc.queryForObject(
                        "select exists(select 1 from conversation_members where conversation_id = ? and user_id = ?)",
                        Boolean.class, convId, reporter);
                if (!Boolean.TRUE.equals(member)) {
                    throw AppException.of(ErrorCode.FORBIDDEN, "Not a member of this conversation");
                }
                yield (UUID) rows.get(0).get("sender_id");
            }
            default -> throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid target type");
        };
    }

    private UUID queryTargetOwner(String sql, UUID id) {
        List<UUID> rows = jdbc.queryForList(sql, UUID.class, id);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Report target not found");
        }
        return rows.get(0);
    }

    private Map<String, Object> snapshot(String targetType, String targetId) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("targetType", targetType);
        snap.put("targetId", targetId);
        snap.put("capturedAt", Instant.now().toString());
        switch (targetType) {
            case "POST" -> snap.put("post", jdbc.queryForList(
                    "select id, author_id, type, is_anonymous, content, location_tag, status, created_at from posts where id = ?",
                    parseUuid(targetId)).stream().findFirst().orElse(null));
            case "COMMENT" -> snap.put("comment", jdbc.queryForList(
                    "select id, post_id, author_id, is_anonymous, content, created_at from comments where id = ?",
                    parseUuid(targetId)).stream().findFirst().orElse(null));
            case "MESSAGE" -> {
                long msgId = parseLong(targetId);
                Map<String, Object> msg = jdbc.queryForMap(
                        "select id, conversation_id, sender_id, content, created_at from messages where id = ?", msgId);
                snap.put("message", msg);
                snap.put("context", jdbc.queryForList(
                        "select id, sender_id, content, created_at from messages where conversation_id = ? and id <= ? " +
                                "order by id desc limit 6", msg.get("conversation_id"), msgId));
            }
            case "PHOTO" -> snap.put("photo", jdbc.queryForList(
                    "select id, user_id, original_key, status from profile_photos where id = ?",
                    parseUuid(targetId)).stream().findFirst().orElse(null));
            case "USER" -> snap.put("profile", jdbc.queryForList(
                    "select user_id, display_name, bio, is_verified from profiles where user_id = ?",
                    parseUuid(targetId)).stream().findFirst().orElse(null));
            default -> {
            }
        }
        return snap;
    }

    @Override
    public void hideContent(String targetType, String targetId) {
        if ("POST".equals(targetType)) {
            jdbc.update("update posts set status = 'HIDDEN' where id = ?", parseUuid(targetId));
        } else if ("COMMENT".equals(targetType)) {
            jdbc.update("update comments set status = 'HIDDEN' where id = ?", parseUuid(targetId));
        }
    }

    @Override
    public boolean hasOpenReportsAgainst(UUID userId) {
        Integer n = jdbc.queryForObject(
                "select count(*) from reports where target_user_id = ? and status = 'OPEN'", Integer.class, userId);
        return n != null && n > 0;
    }

    @Override
    @Transactional
    public void deleteAccount(UUID userId) {
        if (hasOpenReportsAgainst(userId)) {
            jdbc.update("update users set status = 'PENDING_DELETION', deletion_requested_at = now() where id = ?", userId);
            events.publishEvent(new AccountClosedEvent(userId, "PENDING_DELETION"));
            return;
        }
        hardDelete(userId);
    }

    private void purgeUser(UUID userId) {
        events.publishEvent(new AccountClosedEvent(userId, "DELETE"));
        media.deleteUserObjects(userId);
        jdbc.update("delete from users where id = ?", userId);
    }

    @Override
    @Transactional
    public void hardDelete(UUID userId) {
        purgeUser(userId);
        deletionsLog.delete(userId.toString());
    }

    @Override
    public List<Map<String, Object>> listReports(String status) {
        if (status == null || status.isBlank()) {
            return jdbc.queryForList("select " + REPORT_SUMMARY_COLS + " from reports order by (status = 'OPEN') desc, created_at desc limit 200");
        }
        return jdbc.queryForList("select " + REPORT_SUMMARY_COLS + " from reports where status = ? order by created_at desc limit 200", status);
    }

    @Override
    public Map<String, Object> getReport(UUID reportId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select * from reports where id = ?", reportId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Report not found");
        }
        Map<String, Object> row = new LinkedHashMap<>(rows.get(0));
        if (row.get("evidence_snapshot") instanceof PGobject pg && pg.getValue() != null) {
            try {
                row.put("evidence_snapshot", mapper.readValue(pg.getValue(), Object.class));
            } catch (Exception e) {
                row.put("evidence_snapshot", pg.getValue());
            }
        }
        return row;
    }

    @Override
    @Transactional
    public void resolveReport(UUID reportId, boolean dismissed, String actionTaken, UUID adminId) {
        Map<String, Object> report = getReport(reportId);
        jdbc.update("update reports set status = ?, action_taken = ?, handled_by = ?, handled_at = now()" +
                        (dismissed ? ", evidence_snapshot = null" : "") + " where id = ?",
                dismissed ? "DISMISSED" : "RESOLVED", actionTaken, adminId, reportId);
        if (dismissed && report.get("target_user_id") != null) {
            try {
                redis.delete("throttle:reported:" + report.get("target_user_id"));
            } catch (Exception e) {
                log.warn("Throttle flag clear failed");
            }
        }
    }

    @Override
    @Transactional
    public void suspend(UUID userId, Instant until) {
        jdbc.update("update users set status = 'SUSPENDED', suspended_until = ? where id = ?",
                java.sql.Timestamp.from(until), userId);
        events.publishEvent(new AccountClosedEvent(userId, "SUSPENDED"));
    }

    @Override
    @Transactional
    public void unsuspend(UUID userId) {
        jdbc.update("update users set status = 'ACTIVE', suspended_until = null where id = ?", userId);
    }

    @Override
    @Transactional
    public void ban(UUID userId, String reason, UUID adminId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select google_sub from users where id = ?", userId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "User not found");
        }
        String sub = (String) rows.get(0).get("google_sub");
        jdbc.update("insert into banned_accounts (google_sub, reason, banned_by) values (?, ?, ?) " +
                "on conflict (google_sub) do update set reason = excluded.reason", sub, reason, adminId);
        purgeUser(userId);
        deletionsLog.ban(userId.toString(), sub, reason);
    }

    @Override
    @Transactional
    public void unban(String googleSub, UUID adminId) {
        jdbc.update("delete from banned_accounts where google_sub = ?", googleSub);
        deletionsLog.unban(googleSub);
    }
}
