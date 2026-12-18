package vn.union.admin.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.admin.Permission;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.media.MediaApi;
import vn.union.safety.SafetyApi;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final SafetyApi safety;
    private final MediaApi media;
    private final AdminAuditLogRepository audit;
    private final JdbcTemplate jdbc;
    private final PermGuard perm;

    private void log(UUID admin, String action, String targetType, String targetId, String reason) {
        AdminAuditLog entry = new AdminAuditLog();
        entry.setAdminId(admin);
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setReason(reason);
        audit.save(entry);
    }

    private String roleOf(UUID userId) {
        List<String> rows = jdbc.queryForList("select role from users where id = ?", String.class, userId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "User not found");
        }
        return rows.get(0);
    }

    private boolean isAdmin(UUID userId) {
        return "ADMIN".equals(roleOf(userId));
    }

    /** Quản trị viên chỉ được thao tác lên USER; Admin chỉ bị chặn tự thao tác chính mình. */
    private void assertCanActOn(UUID actor, UUID target) {
        if (actor.equals(target)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Cannot act on yourself");
        }
        String targetRole = roleOf(target);
        if ("ADMIN".equals(targetRole)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Cannot act on an Admin");
        }
        if (!isAdmin(actor) && !"USER".equals(targetRole)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Moderators can only act on regular users");
        }
    }

    public Map<String, Object> me(UUID uid) {
        String role = roleOf(uid);
        List<String> permissions = "ADMIN".equals(role)
                ? Arrays.stream(Permission.values()).map(Enum::name).toList()
                : "MODERATOR".equals(role) ? perm.permissionsOf(uid).stream().map(Enum::name).toList() : List.of();
        return Map.of("role", role, "permissions", permissions);
    }

    public Map<String, Object> stats(UUID actor) {
        boolean admin = isAdmin(actor);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("openReports", (admin || perm.has("REPORT_HANDLE")) ? count("select count(*) from reports where status = 'OPEN'") : null);
        out.put("pendingPosts", (admin || perm.has("POST_REVIEW")) ? count("select count(*) from posts where status = 'PENDING'") : null);
        out.put("hiddenPosts", (admin || perm.has("CONTENT_HIDE")) ? count("select count(*) from posts where status = 'HIDDEN'") : null);
        if (admin) {
            out.put("pendingDeletion", jdbc.queryForList(
                            "select id, deletion_requested_at from users where status = 'PENDING_DELETION' order by deletion_requested_at")
                    .stream().map(r -> {
                        java.time.Instant requested = ((java.sql.Timestamp) r.get("deletion_requested_at")).toInstant();
                        long daysLeft = 7 - java.time.temporal.ChronoUnit.DAYS.between(requested, Instant.now());
                        Map<String, Object> m = new LinkedHashMap<>(r);
                        m.put("daysLeft", Math.max(daysLeft, 0));
                        return m;
                    }).toList());
            out.put("pendingDeletionCount", count("select count(*) from users where status = 'PENDING_DELETION'"));
        }
        return out;
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }

    public List<Map<String, Object>> reports(UUID actor, String status) {
        String sql = (status == null || status.isBlank())
                ? "select id, reporter_id, target_type, target_id, target_user_id, reason, detail, status, action_taken, handled_by, handled_at, created_at from reports order by (status = 'OPEN') desc, created_at desc limit 200"
                : "select id, reporter_id, target_type, target_id, target_user_id, reason, detail, status, action_taken, handled_by, handled_at, created_at from reports where status = ? order by created_at desc limit 200";
        List<Map<String, Object>> rows = (status == null || status.isBlank())
                ? jdbc.queryForList(sql) : jdbc.queryForList(sql, status);
        return rows.stream().map(row -> {
            UUID targetUser = (UUID) row.get("target_user_id");
            Map<String, Object> m = new LinkedHashMap<>(row);
            m.put("targetPendingDeletion", targetUser != null && Boolean.TRUE.equals(jdbc.queryForObject(
                    "select exists(select 1 from users where id = ? and status = 'PENDING_DELETION')", Boolean.class, targetUser)));
            return m;
        }).sorted((m1, m2) -> Boolean.compare(Boolean.TRUE.equals(m2.get("targetPendingDeletion")),
                Boolean.TRUE.equals(m1.get("targetPendingDeletion")))).toList();
    }

    public Map<String, Object> report(UUID actor, UUID id) {
        Map<String, Object> report = safety.getReport(id);
        UUID reporter = (UUID) report.get("reporter_id");
        UUID targetUser = (UUID) report.get("target_user_id");
        if (!isAdmin(actor) && (actor.equals(reporter) || actor.equals(targetUser))) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Conflict of interest on this report");
        }
        log(actor, "VIEW_REPORT", "REPORT", id.toString(), null);
        return report;
    }

    @Transactional
    public void resolve(UUID actor, UUID reportId, boolean dismissed, String action, String reason) {
        Map<String, Object> report = safety.getReport(reportId);
        UUID reporter = (UUID) report.get("reporter_id");
        UUID targetUser = (UUID) report.get("target_user_id");
        if (!isAdmin(actor) && (actor.equals(reporter) || actor.equals(targetUser))) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Conflict of interest on this report");
        }
        if ("SUSPEND_7D".equals(action) && !perm.has("USER_SUSPEND")) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Missing USER_SUSPEND permission");
        }
        if ("BAN".equals(action) && !isAdmin(actor)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Only Admin can ban");
        }
        if (targetUser != null && !dismissed) {
            assertCanActOn(actor, targetUser);
        }
        String targetType = (String) report.get("target_type");
        String targetId = (String) report.get("target_id");
        safety.resolveReport(reportId, dismissed, action, actor);
        if (!dismissed && action != null && targetUser != null) {
            switch (action) {
                case "HIDE_CONTENT" -> safety.hideContent(targetType, targetId);
                case "SUSPEND_7D" -> safety.suspend(targetUser, Instant.now().plus(Duration.ofDays(7)));
                case "BAN" -> safety.ban(targetUser, "Report " + reportId + (reason != null ? ": " + reason : ""), actor);
                default -> {
                }
            }
        }
        if (targetUser != null && !"BAN".equals(action) && !safety.hasOpenReportsAgainst(targetUser)) {
            Boolean pendingDel = jdbc.queryForObject(
                    "select exists(select 1 from users where id = ? and status = 'PENDING_DELETION')",
                    Boolean.class, targetUser);
            if (Boolean.TRUE.equals(pendingDel)) {
                safety.hardDelete(targetUser);
            }
        }
        log(actor, "RESOLVE_REPORT", "REPORT", reportId.toString(),
                (dismissed ? "DISMISSED " : "RESOLVED ") + action + (reason != null ? " — " + reason : ""));
    }

    public List<Map<String, Object>> users(UUID actor, String q) {
        String like = q == null ? "%" : "%" + q + "%";
        return jdbc.queryForList(
                "select u.id, u.email, u.role, u.status, u.suspended_until, u.created_at, p.display_name, p.is_verified " +
                        "from users u left join profiles p on p.user_id = u.id " +
                        "where u.email ilike ? or p.display_name ilike ? order by u.created_at desc limit 100", like, like);
    }

    public Map<String, Object> userDetail(UUID actor, UUID userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select u.id, u.email, u.role, u.status, u.suspended_until, u.created_at, p.display_name, p.bio, p.is_verified " +
                        "from users u left join profiles p on p.user_id = u.id where u.id = ?", userId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "User not found");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("user", rows.get(0));
        out.put("photos", jdbc.queryForList(
                        "select id, original_key, status, position from profile_photos where user_id = ? order by position", userId)
                .stream().map(p -> Map.of("id", p.get("id"), "status", p.get("status"),
                        "url", media.signedUrl((String) p.get("original_key")))).toList());
        out.put("reports", jdbc.queryForList(
                "select id, target_type, reason, status, created_at from reports where target_user_id = ? order by created_at desc limit 20", userId));
        out.put("audit", audit.findTop50ByTargetIdOrderByIdDesc(userId.toString()));
        return out;
    }

    @Transactional
    public void suspend(UUID actor, UUID userId, int days) {
        assertCanActOn(actor, userId);
        boolean admin = isAdmin(actor);
        if (!admin && (days < 1 || days > 7)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Moderators can suspend at most 7 days");
        }
        if (days < 1 || days > 30) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Days must be 1..30");
        }
        safety.suspend(userId, Instant.now().plus(Duration.ofDays(days)));
        log(actor, "SUSPEND_USER", "USER", userId.toString(), "Khóa " + days + " ngày");
    }

    @Transactional
    public void unsuspend(UUID actor, UUID userId) {
        assertCanActOn(actor, userId);
        safety.unsuspend(userId);
        log(actor, "UNSUSPEND_USER", "USER", userId.toString(), "Mở khóa");
    }

    @Transactional
    public void ban(UUID actor, UUID userId, String reason) {
        if (actor.equals(userId)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Cannot ban yourself");
        }
        if ("ADMIN".equals(roleOf(userId))) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Cannot ban an Admin");
        }
        if (reason == null || reason.isBlank()) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Reason required");
        }
        safety.ban(userId, reason, actor);
        log(actor, "BAN_USER", "USER", userId.toString(), reason);
    }

    @Transactional
    public void unban(UUID actor, String googleSub) {
        safety.unban(googleSub, actor);
        log(actor, "UNBAN", "GOOGLE_SUB", googleSub, "Gỡ cấm");
    }

    public List<Map<String, Object>> bans(UUID actor) {
        return jdbc.queryForList("select google_sub, reason, banned_at from banned_accounts order by banned_at desc")
                .stream().map(r -> {
                    String sub = (String) r.get("google_sub");
                    Map<String, Object> m = new LinkedHashMap<>(r);
                    m.put("google_sub", sub.length() > 8 ? sub.substring(0, 4) + "…" + sub.substring(sub.length() - 4) : "…");
                    m.put("google_sub_full", sub);
                    return m;
                }).toList();
    }

    @Transactional
    public void deletePhoto(UUID actor, UUID photoId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select user_id, original_key, blurred_key from profile_photos where id = ?", photoId);
        if (rows.isEmpty()) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Photo not found");
        }
        UUID owner = (UUID) rows.get(0).get("user_id");
        assertCanActOn(actor, owner);
        jdbc.update("update profile_photos set status = 'REMOVED' where id = ?", photoId);
        media.deleteObject((String) rows.get(0).get("original_key"));
        media.deleteObject((String) rows.get(0).get("blurred_key"));
        log(actor, "REMOVE_PHOTO", "PHOTO", photoId.toString(), "Gỡ ảnh vi phạm");
    }

    public List<Map<String, Object>> posts(UUID actor, String status) {
        String st = status == null || status.isBlank() ? "PENDING" : status;
        return jdbc.queryForList(
                "select p.id, p.type, p.is_anonymous, p.status, p.content, p.reaction_count, p.comment_count, p.created_at, " +
                        "p.author_id, u.created_at as author_created_at from posts p join users u on u.id = p.author_id " +
                        "where p.status = ? order by p.created_at desc limit 100", st).stream().map(row -> {
            Map<String, Object> m = new LinkedHashMap<>(row);
            List<String> reasons = new ArrayList<>();
            if (((java.sql.Timestamp) row.get("author_created_at")).toInstant().isAfter(Instant.now().minus(Duration.ofDays(3)))) {
                reasons.add("Tài khoản mới (< 3 ngày)");
            }
            String content = String.valueOf(row.get("content"));
            if (content.matches(".*(\\+84|0)\\d{9}.*")) reasons.add("Có số điện thoại");
            if (content.matches(".*(https?://|www\\.).*")) reasons.add("Có link");
            Integer reportCount = jdbc.queryForObject(
                    "select count(distinct reporter_id) from reports where target_type = 'POST' and target_id = ? and status = 'OPEN'",
                    Integer.class, row.get("id").toString());
            if (reportCount != null && reportCount >= 3) reasons.add("Đủ 3 report");
            m.put("pendingReasons", reasons);
            return m;
        }).toList();
    }

    @Transactional
    public void approvePost(UUID actor, UUID postId, String reason) {
        int n = jdbc.update("update posts set status = 'PUBLISHED' where id = ? and status = 'PENDING'", postId);
        if (n == 0) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Pending post not found");
        }
        log(actor, "APPROVE_POST", "POST", postId.toString(), reason != null ? reason : "Duyệt bài");
    }

    @Transactional
    public void rejectPost(UUID actor, UUID postId, String reason) {
        int n = jdbc.update("update posts set status = 'DELETED' where id = ? and status = 'PENDING'", postId);
        if (n == 0) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Pending post not found");
        }
        log(actor, "REJECT_POST", "POST", postId.toString(), reason != null ? reason : "Từ chối bài");
    }

    @Transactional
    public void hidePost(UUID actor, UUID postId) {
        int n = jdbc.update("update posts set status = 'HIDDEN' where id = ? and status in ('PUBLISHED','PENDING')", postId);
        if (n == 0) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Post not found");
        }
        log(actor, "HIDE_POST", "POST", postId.toString(), "Ẩn bài");
    }

    @Transactional
    public void unhidePost(UUID actor, UUID postId) {
        int n = jdbc.update("update posts set status = 'PUBLISHED' where id = ? and status = 'HIDDEN'", postId);
        if (n == 0) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Hidden post not found");
        }
        log(actor, "UNHIDE_POST", "POST", postId.toString(), "Hiện lại bài");
    }

    @Transactional
    public void hideComment(UUID actor, UUID commentId) {
        int n = jdbc.update("update comments set status = 'HIDDEN' where id = ? and status = 'PUBLISHED'", commentId);
        if (n == 0) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Comment not found");
        }
        log(actor, "HIDE_COMMENT", "COMMENT", commentId.toString(), "Ẩn bình luận");
    }

    public List<Map<String, Object>> moderators(UUID actor) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select u.id, u.email, u.role, p.display_name from users u left join profiles p on p.user_id = u.id " +
                        "where u.role in ('MODERATOR','ADMIN') order by u.role desc, u.created_at");
        return rows.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>(r);
            m.put("permissions", "ADMIN".equals(r.get("role"))
                    ? Arrays.stream(Permission.values()).map(Enum::name).toList()
                    : jdbc.queryForList("select permission from moderator_permissions where user_id = ? order by permission",
                    String.class, r.get("id")));
            return m;
        }).toList();
    }

    @Transactional
    public void changeRole(UUID actor, UUID targetId, String role, List<String> permissions, String reason) {
        if (actor.equals(targetId)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Cannot change your own role");
        }
        String targetRole = roleOf(targetId);
        if ("ADMIN".equals(targetRole)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Cannot change an Admin's role via UI");
        }
        if (!Set.of("USER", "MODERATOR").contains(role)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Role must be USER or MODERATOR");
        }
        Set<String> valid = Arrays.stream(Permission.values()).map(Enum::name).collect(Collectors.toSet());
        List<String> perms = permissions == null ? List.of() : permissions.stream().distinct().toList();
        if (!valid.containsAll(perms)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid permission");
        }
        jdbc.update("update users set role = ? where id = ?", role, targetId);
        jdbc.update("delete from moderator_permissions where user_id = ?", targetId);
        if ("MODERATOR".equals(role)) {
            for (String p : perms) {
                jdbc.update("insert into moderator_permissions (user_id, permission, granted_by) values (?, ?, ?) on conflict do nothing",
                        targetId, p, actor);
            }
        }
        perm.evict(targetId);
        log(actor, "CHANGE_ROLE", "USER", targetId.toString(),
                (reason != null ? reason + " — " : "") + "role=" + role + " perms=" + perms);
    }

    public List<AdminAuditLog> auditLogs(UUID actor, String action) {
        boolean admin = isAdmin(actor);
        if (action != null && !action.isBlank()) {
            return admin ? audit.findByActionOrderByIdDesc(action) : audit.findByAdminIdAndActionOrderByIdDesc(actor, action);
        }
        return admin ? audit.findTop200ByOrderByIdDesc() : audit.findByAdminIdOrderByIdDesc(actor);
    }
}
