package vn.union.pulse.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.RateLimiter;
import vn.union.connect.ConnectApi;
import vn.union.media.MediaApi;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class PulseService {

    private static final Set<String> TYPES = Set.of("CONFESSION", "MISSED_CONNECTION", "QUESTION", "MARKET", "ROOMMATE");
    private static final Set<String> ANON_TYPES = Set.of("CONFESSION", "MISSED_CONNECTION");
    private static final Pattern PHONE = Pattern.compile("(\\+84|0)\\d{9}");
    private static final Pattern LINK = Pattern.compile("https?://|www\\.");
    private static final List<String> SENSITIVE = List.of("cá độ", "lô đề", "vay tiền", "kiếm tiền online", "khỏa thân");

    private final PostRepository posts;
    private final JdbcTemplate jdbc;
    private final MediaApi media;
    private final RateLimiter limiter;
    private final ConnectApi connect;
    private final ApplicationEventPublisher events;

    public record PostRequest(String type, String content, Boolean anonymous, String campusCode,
                              String locationTag, Instant seenAt, List<String> tmpKeys) {
    }

    @Transactional
    public Map<String, Object> createPost(UUID uid, PostRequest req) {
        if (req.type() == null || !TYPES.contains(req.type())) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid post type");
        }
        if (req.content() == null || req.content().isBlank() || req.content().length() > 5000) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Content 1-5000 chars");
        }
        if (!limiter.allow("rl:user:post:" + uid, 10, Duration.ofHours(1))) {
            throw AppException.of(ErrorCode.RATE_LIMITED, "Too many posts, slow down");
        }
        boolean anonymous = Boolean.TRUE.equals(req.anonymous()) || ANON_TYPES.contains(req.type());
        Short campusId = null;
        if (req.campusCode() != null) {
            List<Short> ids = jdbc.queryForList("select id from campuses where code = ?", Short.class, req.campusCode());
            campusId = ids.isEmpty() ? null : ids.get(0);
        }
        boolean isNew = Boolean.TRUE.equals(jdbc.queryForObject(
                "select created_at > now() - interval '3 days' from users where id = ?", Boolean.class, uid));
        String lower = req.content().toLowerCase();
        boolean suspicious = isNew || PHONE.matcher(req.content()).find() || LINK.matcher(req.content()).find()
                || SENSITIVE.stream().anyMatch(lower::contains);

        Post p = new Post();
        p.setId(UUID.randomUUID());
        p.setAuthorId(uid);
        p.setSchoolId((short) 1);
        p.setCampusId(campusId);
        p.setType(req.type());
        p.setAnonymous(anonymous);
        p.setContent(req.content());
        p.setLocationTag("MISSED_CONNECTION".equals(req.type()) ? req.locationTag() : null);
        p.setSeenAt("MISSED_CONNECTION".equals(req.type()) ? req.seenAt() : null);
        p.setStatus(suspicious ? "PENDING" : "PUBLISHED");
        posts.saveAndFlush(p);

        if (req.tmpKeys() != null) {
            if (req.tmpKeys().size() > 4) {
                throw AppException.of(ErrorCode.BAD_REQUEST, "Max 4 images");
            }
            short pos = 0;
            for (String tmpKey : req.tmpKeys()) {
                String key = media.processPostMedia(uid, p.getId(), tmpKey);
                jdbc.update("insert into post_media (post_id, object_key, position) values (?, ?, ?)", p.getId(), key, pos++);
            }
        }
        return Map.of("id", p.getId(), "status", p.getStatus());
    }

    public List<Map<String, Object>> feed(UUID viewer, String campus, String type, String cursor, int limit) {
        int capped = Math.min(Math.max(limit, 1), 30);
        StringBuilder sql = new StringBuilder(
                "select p.id, p.author_id, p.type, p.is_anonymous, p.content, p.location_tag, p.seen_at, " +
                        "p.reaction_count, p.comment_count, p.created_at, c.code as campus_code, u.status as author_status " +
                        "from posts p join users u on u.id = p.author_id and u.status = 'ACTIVE' " +
                        "left join campuses c on c.id = p.campus_id where p.status = 'PUBLISHED'");
        List<Object> args = new ArrayList<>();
        if (campus != null && !campus.isBlank()) {
            sql.append(" and c.code = ?");
            args.add(campus);
        }
        if (type != null && !type.isBlank()) {
            sql.append(" and p.type = ?");
            args.add(type);
        }
        if (viewer != null) {
            sql.append(" and not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = p.author_id) " +
                    "or (b.blocker_id = p.author_id and b.blocked_id = ?))");
            args.add(viewer);
            args.add(viewer);
        }
        if (cursor != null && !cursor.isBlank()) {
            sql.append(" and (p.created_at, p.id) < (select created_at, id from posts where id = ?::uuid)");
            args.add(cursor);
        }
        sql.append(" order by p.created_at desc, p.id desc limit ?");
        args.add(capped);
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(view(viewer, row));
        }
        return out;
    }

    public Map<String, Object> getPost(UUID viewer, UUID postId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select p.id, p.author_id, p.type, p.is_anonymous, p.content, p.location_tag, p.seen_at, " +
                        "p.reaction_count, p.comment_count, p.created_at, c.code as campus_code " +
                        "from posts p join users u on u.id = p.author_id and u.status = 'ACTIVE' " +
                        "left join campuses c on c.id = p.campus_id where p.id = ? and p.status = 'PUBLISHED'", postId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Post not found");
        }
        Map<String, Object> row = rows.get(0);
        if (viewer != null && Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from blocks where (blocker_id = ? and blocked_id = ?) or (blocker_id = ? and blocked_id = ?))",
                Boolean.class, viewer, row.get("author_id"), row.get("author_id"), viewer))) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Post not found");
        }
        return view(viewer, row);
    }

    private Map<String, Object> view(UUID viewer, Map<String, Object> row) {
        boolean anonymous = Boolean.TRUE.equals(row.get("is_anonymous")) || ANON_TYPES.contains(row.get("type"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", row.get("id"));
        out.put("type", row.get("type"));
        out.put("campusCode", row.get("campus_code"));
        out.put("commentCount", row.get("comment_count"));
        out.put("reactionCount", row.get("reaction_count"));
        out.put("createdAt", row.get("created_at"));
        if (viewer == null && anonymous) {
            return out;
        }
        String content = (String) row.get("content");
        if (viewer == null) {
            out.put("content", content.length() > 140 ? content.substring(0, 140) + "…" : content);
        } else {
            out.put("content", content);
            out.put("locationTag", row.get("location_tag"));
            out.put("seenAt", row.get("seen_at"));
            out.put("media", jdbc.queryForList("select id, object_key from post_media where post_id = ? order by position", row.get("id"))
                    .stream().map(m -> Map.of("id", m.get("id"), "url", media.signedUrl((String) m.get("object_key")))).toList());
            out.put("reactedByMe", viewer != null && Boolean.TRUE.equals(jdbc.queryForObject(
                    "select exists(select 1 from post_reactions where post_id = ? and user_id = ?)", Boolean.class, row.get("id"), viewer)));
        }
        UUID authorId = (UUID) row.get("author_id");
        if (anonymous) {
            out.put("anonymous", true);
            out.put("authorDisplay", viewer != null && viewer.equals(authorId) ? "Tác giả" : "Ẩn danh");
        } else {
            out.put("anonymous", false);
            out.put("authorId", authorId);
            List<Map<String, Object>> author = jdbc.queryForList(
                    "select p.display_name from profiles p where p.user_id = ?", authorId);
            out.put("authorName", author.isEmpty() ? null : author.get(0).get("display_name"));
            List<Map<String, Object>> ph = jdbc.queryForList(
                    "select original_key, blurred_key from profile_photos where user_id = ? and status = 'ACTIVE' order by position limit 1", authorId);
            out.put("authorAvatar", ph.isEmpty() ? null
                    : media.signedPhotoUrl(viewer, authorId, (String) ph.get(0).get("original_key"), (String) ph.get(0).get("blurred_key")));
        }
        return out;
    }

    @Transactional
    public Map<String, Object> react(UUID uid, UUID postId, String type) {
        getPost(uid, postId);
        int deleted = jdbc.update("delete from post_reactions where post_id = ? and user_id = ?", postId, uid);
        boolean reacted = deleted == 0;
        if (reacted) {
            jdbc.update("insert into post_reactions (post_id, user_id, type) values (?, ?, ?)", postId, uid, type == null ? "LIKE" : type);
        }
        jdbc.update("update posts set reaction_count = (select count(*) from post_reactions where post_id = ?) where id = ?", postId, postId);
        return Map.of("reacted", reacted);
    }

    public List<Map<String, Object>> comments(UUID viewer, UUID postId) {
        getPost(viewer, postId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select cm.id, cm.author_id, cm.is_anonymous, cm.content, cm.created_at, cm.parent_id, " +
                        "p.author_id as post_author_id, a.alias_no " +
                        "from comments cm join users u on u.id = cm.author_id and u.status = 'ACTIVE' " +
                        "join posts p on p.id = cm.post_id " +
                        "left join post_anon_aliases a on a.post_id = cm.post_id and a.user_id = cm.author_id " +
                        "where cm.post_id = ? and cm.status = 'PUBLISHED' " +
                        "and not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = cm.author_id) " +
                        "or (b.blocker_id = cm.author_id and b.blocked_id = ?)) " +
                        "order by cm.created_at", postId, viewer, viewer);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("id", row.get("id"));
            c.put("content", row.get("content"));
            c.put("createdAt", row.get("created_at"));
            c.put("parentId", row.get("parent_id"));
            boolean anon = Boolean.TRUE.equals(row.get("is_anonymous"));
            c.put("anonymous", anon);
            if (anon) {
                Object aliasNo = row.get("alias_no");
                boolean isAuthor = row.get("author_id").equals(row.get("post_author_id"));
                c.put("authorDisplay", isAuthor ? "Tác giả" : "Ẩn danh #" + (aliasNo != null ? aliasNo : "?"));
            } else {
                c.put("authorId", row.get("author_id"));
                c.put("authorName", jdbc.queryForObject("select display_name from profiles where user_id = ?",
                        String.class, row.get("author_id")));
            }
            out.add(c);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> addComment(UUID uid, UUID postId, String content, boolean anonymous, UUID parentId) {
        getPost(uid, postId);
        UUID postAuthorId = jdbc.queryForObject("select author_id from posts where id = ?", UUID.class, postId);
        if (content == null || content.isBlank() || content.length() > 1000) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Comment 1-1000 chars");
        }
        if (!limiter.allow("rl:user:comment:" + uid, 30, Duration.ofHours(1))) {
            throw AppException.of(ErrorCode.RATE_LIMITED, "Too many comments");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("insert into comments (id, post_id, parent_id, author_id, is_anonymous, content) values (?, ?, ?, ?, ?, ?)",
                id, postId, parentId, uid, anonymous, content);
        String aliasDisplay = null;
        if (anonymous) {
            boolean isAuthor = uid.equals(postAuthorId);
            List<Integer> existing = jdbc.queryForList(
                    "select alias_no from post_anon_aliases where post_id = ? and user_id = ?",
                    Integer.class, postId, uid);
            int aliasNo;
            if (!existing.isEmpty()) {
                aliasNo = existing.get(0);
            } else {
                jdbc.queryForObject("select id from posts where id = ? for update", UUID.class, postId);
                aliasNo = isAuthor ? 0 : nextAliasNo(postId);
                jdbc.update("insert into post_anon_aliases (post_id, user_id, alias_no) values (?, ?, ?) on conflict (post_id, user_id) do nothing",
                        postId, uid, aliasNo);
                aliasNo = jdbc.queryForObject(
                        "select alias_no from post_anon_aliases where post_id = ? and user_id = ?", Integer.class, postId, uid);
            }
            aliasDisplay = isAuthor ? "Tác giả" : "Ẩn danh #" + aliasNo;
        }
        jdbc.update("update posts set comment_count = (select count(*) from comments where post_id = ? and status = 'PUBLISHED') where id = ?", postId, postId);
        events.publishEvent(new CommentCreatedEvent(postId, postAuthorId, uid, anonymous, aliasDisplay));
        return Map.of("id", id);
    }

    private int nextAliasNo(UUID postId) {
        Integer max = jdbc.queryForObject("select coalesce(max(alias_no), 0) from post_anon_aliases where post_id = ?", Integer.class, postId);
        return (max == null ? 0 : max) + 1;
    }

    @Transactional
    public Map<String, Object> itsMe(UUID uid, UUID postId, String message) {
        Map<String, Object> post = getPost(uid, postId);
        UUID postAuthorId = jdbc.queryForObject("select author_id from posts where id = ?", UUID.class, postId);
        if (!"MISSED_CONNECTION".equals(post.get("type"))) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Only MISSED_CONNECTION posts");
        }
        if (uid.equals(postAuthorId)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "This is your own post");
        }
        UUID claimId = UUID.randomUUID();
        jdbc.update("insert into post_its_me_claims (id, post_id, user_id, message) values (?, ?, ?, ?) on conflict (post_id, user_id) do nothing",
                claimId, postId, uid, message);
        UUID existing = jdbc.queryForObject("select id from post_its_me_claims where post_id = ? and user_id = ?", UUID.class, postId, uid);
        events.publishEvent(new ItsMeEvent(postId, postAuthorId, uid, existing));
        return Map.of("claimId", existing);
    }

    @Transactional
    public Map<String, Object> approveItsMe(UUID author, UUID postId, UUID claimId) {
        getPost(author, postId);
        UUID postAuthorId = jdbc.queryForObject("select author_id from posts where id = ?", UUID.class, postId);
        if (!author.equals(postAuthorId)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Only the author can approve");
        }
        List<Map<String, Object>> claims = jdbc.queryForList(
                "select * from post_its_me_claims where id = ? and post_id = ? and status = 'PENDING'", claimId, postId);
        if (claims.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Claim not found");
        }
        UUID claimant = (UUID) claims.get(0).get("user_id");
        ConnectApi.MatchResult match = connect.createMatch(author, claimant, "DATE", "MISSED_CONNECTION");
        jdbc.update("update post_its_me_claims set status = 'APPROVED', match_id = ? where id = ?", match.matchId(), claimId);
        return Map.of("matchId", match.matchId(), "conversationId", match.conversationId());
    }

    public record ItsMeEvent(UUID postId, UUID authorId, UUID claimantId, UUID claimId) {
    }
}
