package vn.union.crush.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.RateLimiter;
import vn.union.connect.ConnectApi;
import vn.union.media.MediaApi;
import vn.union.safety.SafetyApi;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CrushService {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private final SecretCrushRepository crushes;
    private final JdbcTemplate jdbc;
    private final RateLimiter limiter;
    private final ConnectApi connect;
    private final MediaApi media;
    private final SafetyApi safety;
    private final ApplicationEventPublisher events;

    public List<Map<String, Object>> search(UUID me, String q, Short facultyId, String cohort) {
        StringBuilder sql = new StringBuilder(
                "select p.user_id, p.display_name, p.cohort, p.is_verified, c.code as campus_code, f.name as faculty_name " +
                        "from profiles p join users u on u.id = p.user_id and u.status = 'ACTIVE' " +
                        "left join campuses c on c.id = p.campus_id left join faculties f on f.id = p.faculty_id " +
                        "where p.crush_discoverable = true and p.user_id <> ? " +
                        "and not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = p.user_id) " +
                        "or (b.blocker_id = p.user_id and b.blocked_id = ?))");
        List<Object> args = new ArrayList<>(List.of(me, me, me));
        if (q != null && !q.isBlank()) {
            sql.append(" and p.display_name ilike ?");
            args.add("%" + q + "%");
        }
        if (facultyId != null) {
            sql.append(" and p.faculty_id = ?");
            args.add(facultyId);
        }
        if (cohort != null && !cohort.isBlank()) {
            sql.append(" and p.cohort = ?");
            args.add(cohort);
        }
        sql.append(" order by p.last_active_at desc limit 20");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            UUID id = (UUID) row.get("user_id");
            Map<String, Object> item = new LinkedHashMap<>(row);
            List<Map<String, Object>> ph = jdbc.queryForList(
                    "select original_key, blurred_key from profile_photos where user_id = ? and status = 'ACTIVE' order by position limit 1", id);
            item.put("avatar", ph.isEmpty() ? null
                    : media.signedPhotoUrl(me, id, (String) ph.get(0).get("original_key"), (String) ph.get(0).get("blurred_key")));
            out.add(item);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> create(UUID me, UUID target) {
        if (me.equals(target)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Cannot crush yourself");
        }
        Integer ok = jdbc.queryForObject(
                "select count(*) from users u join profiles p on p.user_id = u.id " +
                        "where u.id = ? and u.status = 'ACTIVE' and p.crush_discoverable = true", Integer.class, target);
        if (ok == null || ok == 0 || safety.blockedBetween(me, target)) {
            throw AppException.of(ErrorCode.NOT_FOUND, "User not available");
        }
        Instant startOfDay = LocalDate.now(VN).atStartOfDay(VN).toInstant();
        long createdToday = crushes.createdToday(me, startOfDay).size();
        if (createdToday >= 2) {
            throw AppException.of(ErrorCode.QUOTA_EXCEEDED, "Max 2 new crushes per day");
        }
        if (crushes.countByFromUserIdAndStatusAndExpiresAtAfter(me, "PENDING", Instant.now()) >= 3) {
            throw AppException.of(ErrorCode.QUOTA_EXCEEDED, "Max 3 pending crushes");
        }
        if (crushes.findByFromUserIdAndTargetUserIdAndStatus(me, target, "PENDING").isPresent()) {
            throw AppException.of(ErrorCode.CONFLICT, "Already crushing this person");
        }
        String key = "crush:daily:" + me + ":" + LocalDate.now(VN).format(DateTimeFormatter.BASIC_ISO_DATE);
        long redisCount = limiter.incr(key, Duration.ofHours(24));
        if (redisCount < 0) {
            redisCount = createdToday + 1;
        }
        if (redisCount > 2) {
            throw AppException.of(ErrorCode.QUOTA_EXCEEDED, "Max 2 new crushes per day");
        }

        var reciprocal = crushes.findByFromUserIdAndTargetUserIdAndStatus(target, me, "PENDING")
                .filter(c -> c.getExpiresAt().isAfter(Instant.now()));
        SecretCrush mine = new SecretCrush();
        mine.setId(UUID.randomUUID());
        mine.setFromUserId(me);
        mine.setTargetUserId(target);
        mine.setExpiresAt(Instant.now().plus(Duration.ofDays(30)));
        if (reciprocal.isPresent()) {
            ConnectApi.MatchResult match = connect.createMatch(me, target, "DATE", "SECRET_CRUSH");
            mine.setStatus("MATCHED");
            mine.setMatchId(match.matchId());
            mine.setMatchedAt(Instant.now());
            crushes.save(mine);
            SecretCrush other = reciprocal.get();
            other.setStatus("MATCHED");
            other.setMatchId(match.matchId());
            other.setMatchedAt(Instant.now());
            crushes.save(other);
            events.publishEvent(new CrushMatchedEvent(me, target, match.matchId(), match.conversationId()));
            return Map.of("matched", true, "matchId", match.matchId(), "conversationId", match.conversationId());
        }
        mine.setStatus("PENDING");
        crushes.save(mine);
        return Map.of("matched", false, "crushId", mine.getId());
    }

    public List<Map<String, Object>> mine(UUID me) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (SecretCrush c : crushes.findByFromUserIdAndStatusInOrderByCreatedAtDesc(me, List.of("PENDING", "MATCHED"))) {
            if ("PENDING".equals(c.getStatus()) && c.getExpiresAt().isBefore(Instant.now())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", c.getId());
            item.put("status", c.getStatus());
            item.put("createdAt", c.getCreatedAt());
            item.put("matchId", c.getMatchId());
            item.put("target", jdbc.queryForList(
                    "select p.user_id, p.display_name, p.cohort from profiles p join users u on u.id = p.user_id " +
                            "where p.user_id = ? and u.status = 'ACTIVE'", c.getTargetUserId()));
            out.add(item);
        }
        return out;
    }

    @Transactional
    public void cancel(UUID me, UUID crushId) {
        SecretCrush c = crushes.findById(crushId)
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "Crush not found"));
        if (!c.getFromUserId().equals(me) || !"PENDING".equals(c.getStatus())) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Crush not found");
        }
        c.setStatus("CANCELLED");
        crushes.save(c);
    }

    public Map<String, Object> hints(UUID me) {
        Long count = jdbc.queryForObject(
                "select count(*) from secret_crushes where target_user_id = ? and status = 'PENDING' and expires_at > now()",
                Long.class, me);
        return Map.of("pendingCount", count == null ? 0 : count);
    }

    public Map<String, Object> inviteLink(UUID me, String webBase) {
        String code;
        try {
            code = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(me.toString().getBytes(StandardCharsets.UTF_8))).substring(0, 12);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return Map.of("code", code, "url", webBase + "/c/" + code);
    }
}
