package vn.union.connect.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.chat.ChatApi;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.RateLimiter;
import vn.union.connect.ConnectApi;
import vn.union.media.MediaApi;
import vn.union.safety.SafetyApi;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConnectService implements ConnectApi {

    private static final Set<String> MODES = Set.of("DATE", "BFF", "STUDY");
    private static final Set<String> LIKE_DIRECTIONS = Set.of("LIKE", "SUPER");

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final RateLimiter limiter;
    private final ObjectMapper mapper;
    private final MediaApi media;
    private final SafetyApi safety;
    private final ChatApi chat;
    private final ApplicationEventPublisher events;

    public List<Map<String, Object>> feed(UUID me, String mode) {
        if (!MODES.contains(mode)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid mode");
        }
        List<UUID> candidates = cachedCandidates(me, mode);
        if (candidates == null) {
            candidates = queryCandidates(me, mode);
            cacheCandidates(me, mode, candidates);
        }
        List<Map<String, Object>> cards = new ArrayList<>();
        for (UUID id : candidates) {
            if (cards.size() >= 10) {
                break;
            }
            Integer ok = jdbc.queryForObject(
                    "select count(*) from users u join profiles p on p.user_id = u.id " +
                            "where u.id = ? and u.status = 'ACTIVE' " +
                            "and not exists(select 1 from swipes s where s.swiper_id = ? and s.target_id = u.id and s.mode = ?) " +
                            "and not exists(select 1 from matches m where m.mode = ? and ((m.user_a = ? and m.user_b = u.id) or (m.user_a = u.id and m.user_b = ?))) " +
                            "and not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = u.id) or (b.blocker_id = u.id and b.blocked_id = ?))",
                    Integer.class, id, me, mode, mode, me, me, me, me);
            if (ok == null || ok == 0) {
                continue;
            }
            cards.add(card(me, id));
        }
        jdbc.update("update profiles set last_active_at = now() where user_id = ?", me);
        jdbc.update("update users set inactivity_notice_at = null where id = ? and inactivity_notice_at is not null", me);
        return cards;
    }

    private List<UUID> queryCandidates(UUID me, String mode) {
        Map<String, Object> my = jdbc.queryForMap(
                "select p.gender, p.is_verified, coalesce(pm.interested_in, '{MALE,FEMALE,OTHER}') as interested_in, " +
                        "coalesce(pm.age_min, 18) as age_min, coalesce(pm.age_max, 30) as age_max, " +
                        "pm.campus_filter, coalesce(pm.verified_only, false) as verified_only " +
                        "from profiles p left join profile_modes pm on pm.user_id = p.user_id and pm.mode = ? where p.user_id = ?",
                mode, me);
        String[] interestedIn;
        try {
            Object arr = my.get("interested_in");
            interestedIn = arr instanceof java.sql.Array sqlArr ? (String[]) sqlArr.getArray()
                    : arr instanceof String[] s ? s : new String[]{"MALE", "FEMALE", "OTHER"};
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
        return jdbc.queryForList(
                "select p.user_id from profiles p " +
                        "join profile_modes pm on pm.user_id = p.user_id and pm.mode = ? and pm.is_active " +
                        "join users u on u.id = p.user_id and u.status = 'ACTIVE' " +
                        "where p.school_id = 1 and p.user_id <> ? " +
                        "and (? = false or p.is_verified = true) " +
                        "and (pm.verified_only = false or ? = true) " +
                        "and p.gender = any(?) and ? = any(pm.interested_in) " +
                        "and (?::smallint[] is null or p.campus_id = any(?::smallint[])) " +
                        "and date_part('year', age(p.birth_date)) between ? and ? " +
                        "and not exists(select 1 from swipes s where s.swiper_id = ? and s.target_id = p.user_id and s.mode = ?) " +
                        "and not exists(select 1 from matches m where m.mode = ? and ((m.user_a = ? and m.user_b = p.user_id) or (m.user_a = p.user_id and m.user_b = ?))) " +
                        "and not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = p.user_id) " +
                        "or (b.blocker_id = p.user_id and b.blocked_id = ?)) " +
                        "order by p.is_verified desc, " +
                        "(select count(*) from user_interests ui1 join user_interests ui2 using (interest_id) " +
                        "where ui1.user_id = ? and ui2.user_id = p.user_id) desc, p.last_active_at desc limit 50",
                UUID.class, mode, me, my.get("verified_only"), my.get("is_verified"),
                interestedIn, my.get("gender"), my.get("campus_filter"), my.get("campus_filter"),
                my.get("age_min"), my.get("age_max"), me, mode, mode, me, me, me, me, me);
    }

    private List<UUID> cachedCandidates(UUID me, String mode) {
        try {
            String json = redis.opsForValue().get("feed:candidates:" + me + ":" + mode);
            return json == null ? null : mapper.readValue(json, new TypeReference<List<UUID>>() {
            });
        } catch (RedisSystemException e) {
            log.warn("Feed cache read failed, falling back to PostgreSQL");
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private void cacheCandidates(UUID me, String mode, List<UUID> ids) {
        try {
            redis.opsForValue().set("feed:candidates:" + me + ":" + mode, mapper.writeValueAsString(ids), Duration.ofMinutes(10));
        } catch (RedisSystemException e) {
            log.warn("Feed cache write failed (Redis full?), continuing without cache");
        } catch (Exception e) {
            log.warn("Feed cache serialize failed");
        }
    }

    private Map<String, Object> card(UUID viewer, UUID target) {
        Map<String, Object> p = jdbc.queryForMap(
                "select p.user_id, p.display_name, p.gender, p.bio, p.is_verified, p.blind_mode, p.cohort, " +
                        "date_part('year', age(p.birth_date))::int as age, c.code as campus_code, c.name as campus_name, f.name as faculty_name " +
                        "from profiles p left join campuses c on c.id = p.campus_id left join faculties f on f.id = p.faculty_id where p.user_id = ?",
                target);
        List<Map<String, Object>> photos = jdbc.queryForList(
                "select id, original_key, blurred_key from profile_photos where user_id = ? and status = 'ACTIVE' order by position", target);
        List<Map<String, Object>> photoViews = photos.stream().map(ph -> Map.<String, Object>of(
                "id", ph.get("id"),
                "url", media.signedPhotoUrl(viewer, target, (String) ph.get("original_key"), (String) ph.get("blurred_key")))).toList();
        Map<String, Object> out = new LinkedHashMap<>(p);
        out.put("photos", photoViews);
        out.put("interests", jdbc.queryForList(
                "select i.id, i.name from user_interests ui join interests i on i.id = ui.interest_id where ui.user_id = ?", target));
        return out;
    }

    @Transactional
    public Map<String, Object> swipe(UUID me, UUID target, String mode, String direction) {
        if (!MODES.contains(mode) || !Set.of("LIKE", "PASS", "SUPER").contains(direction)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid mode or direction");
        }
        if (target == null || me.equals(target)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Cannot swipe yourself");
        }
        Integer active = jdbc.queryForObject("select count(*) from users where id = ? and status = 'ACTIVE'", Integer.class, target);
        if (active == null || active == 0 || safety.blockedBetween(me, target)) {
            throw AppException.of(ErrorCode.NOT_FOUND, "User not available");
        }
        if (LIKE_DIRECTIONS.contains(direction)) {
            int limit = swipeLimit(me);
            String key = "swipe:quota:" + me + ":" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
            long used = limiter.incr(key, Duration.ofHours(24));
            if (used < 0) {
                Long existing = jdbc.queryForObject(
                        "select count(*) from swipes where swiper_id = ? and direction in ('LIKE','SUPER') and created_at >= current_date",
                        Long.class, me);
                used = (existing == null ? 0 : existing) + 1;
            }
            if (used > limit) {
                throw AppException.of(ErrorCode.QUOTA_EXCEEDED, "Daily like quota reached");
            }
        }
        jdbc.update("insert into swipes (swiper_id, target_id, mode, direction) values (?, ?, ?, ?) on conflict do nothing",
                me, target, mode, direction);
        if (LIKE_DIRECTIONS.contains(direction) && !wasUnmatched(me, target, mode)) {
            Integer reciprocal = jdbc.queryForObject(
                    "select count(*) from swipes where swiper_id = ? and target_id = ? and mode = ? and direction in ('LIKE','SUPER')",
                    Integer.class, target, me, mode);
            if (reciprocal != null && reciprocal > 0) {
                MatchResult result = createMatch(me, target, mode, "SWIPE");
                return Map.of("matched", true, "matchId", result.matchId(), "conversationId", result.conversationId());
            }
        }
        return Map.of("matched", false);
    }

    private boolean wasUnmatched(UUID a, UUID b, String mode) {
        UUID ua = a.toString().compareTo(b.toString()) < 0 ? a : b;
        UUID ub = a.toString().compareTo(b.toString()) < 0 ? b : a;
        Boolean unmatched = jdbc.queryForObject(
                "select exists(select 1 from matches where user_a = ? and user_b = ? and mode = ? and status = 'UNMATCHED')",
                Boolean.class, ua, ub, mode);
        return Boolean.TRUE.equals(unmatched);
    }

    private int swipeLimit(UUID me) {
        Boolean isNew = jdbc.queryForObject("select created_at > now() - interval '3 days' from users where id = ?", Boolean.class, me);
        boolean throttled;
        try {
            throttled = Boolean.TRUE.equals(redis.hasKey("throttle:reported:" + me));
        } catch (Exception e) {
            throttled = false;
        }
        if (throttled) {
            return 5;
        }
        return Boolean.TRUE.equals(isNew) ? 10 : 50;
    }

    @Override
    @Transactional
    public MatchResult createMatch(UUID a, UUID b, String mode, String source) {
        UUID ua = a.toString().compareTo(b.toString()) < 0 ? a : b;
        UUID ub = a.toString().compareTo(b.toString()) < 0 ? b : a;
        boolean blind = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from profiles where user_id in (?, ?) and blind_mode = true)", Boolean.class, ua, ub));
        UUID matchId = UUID.randomUUID();
        int inserted = jdbc.update(
                "insert into matches (id, user_a, user_b, mode, source, is_blind) values (?, ?, ?, ?, ?, ?) on conflict do nothing",
                matchId, ua, ub, mode, source, blind);
        boolean created = inserted > 0;
        if (!created) {
            Map<String, Object> existing = jdbc.queryForMap(
                    "select id, status from matches where user_a = ? and user_b = ? and mode = ?", ua, ub, mode);
            if ("UNMATCHED".equals(existing.get("status"))) {
                throw AppException.of(ErrorCode.CONFLICT, "Match was previously unmatched");
            }
            matchId = (UUID) existing.get("id");
        }
        UUID conversationId = chat.createForMatch(matchId, ua, ub);
        if (created) {
            events.publishEvent(new MatchCreatedEvent(matchId, conversationId, ua, ub, mode, source));
        }
        return new MatchResult(matchId, conversationId, created);
    }

    public List<Map<String, Object>> matches(UUID me) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select m.id, m.mode, m.source, m.is_blind, m.revealed_at, m.created_at, " +
                        "case when m.user_a = ? then m.user_b else m.user_a end as other_id " +
                        "from matches m " +
                        "join users u on u.id = (case when m.user_a = ? then m.user_b else m.user_a end) and u.status = 'ACTIVE' " +
                        "where (m.user_a = ? or m.user_b = ?) and m.status = 'ACTIVE' " +
                        "and not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = u.id) or (b.blocker_id = u.id and b.blocked_id = ?)) " +
                        "order by m.created_at desc",
                me, me, me, me, me, me);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            UUID other = (UUID) row.get("other_id");
            Map<String, Object> card = card(me, other);
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("other", card);
            item.put("conversationId", jdbc.queryForObject("select id from conversations where match_id = ?", UUID.class, row.get("id")));
            out.add(item);
        }
        return out;
    }

    @Transactional
    public void unmatch(UUID me, UUID matchId) {
        int updated = jdbc.update("update matches set status = 'UNMATCHED', unmatched_by = ? " +
                "where id = ? and status = 'ACTIVE' and (user_a = ? or user_b = ?)", me, matchId, me, me);
        if (updated == 0) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Match not found");
        }
    }

    @Transactional
    public Map<String, Object> reveal(UUID me, UUID matchId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select * from matches where id = ? and status = 'ACTIVE'", matchId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Match not found");
        }
        Map<String, Object> m = rows.get(0);
        UUID ua = (UUID) m.get("user_a");
        UUID ub = (UUID) m.get("user_b");
        if (!me.equals(ua) && !me.equals(ub)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Not your match");
        }
        if (m.get("revealed_at") != null) {
            return Map.of("revealed", true);
        }
        boolean mine = me.equals(ua);
        jdbc.update("update matches set " + (mine ? "a_reveal_ok" : "b_reveal_ok") + " = true where id = ?", matchId);
        boolean aOk = mine || Boolean.TRUE.equals(m.get("a_reveal_ok"));
        boolean bOk = !mine || Boolean.TRUE.equals(m.get("b_reveal_ok"));
        if (aOk && bOk) {
            jdbc.update("update matches set revealed_at = now() where id = ?", matchId);
            UUID convId = jdbc.queryForObject("select id from conversations where match_id = ?", UUID.class, matchId);
            jdbc.update("insert into messages (conversation_id, type, content) values (?, 'SYSTEM', 'Cả hai đã mở ảnh — chúc hai bạn trò chuyện vui vẻ!')", convId);
            events.publishEvent(new MatchCreatedEvent(matchId, convId, ua, ub, (String) m.get("mode"), "REVEAL"));
            return Map.of("revealed", true);
        }
        return Map.of("revealed", false);
    }
}
