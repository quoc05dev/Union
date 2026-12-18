package vn.union.admin.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import vn.union.admin.Permission;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component("perm")
@RequiredArgsConstructor
public class PermGuard {

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;

    public boolean has(String permission) {
        Permission required;
        try {
            required = Permission.valueOf(permission);
        } catch (IllegalArgumentException e) {
            return false;
        }
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || "anonymousUser".equals(a.getPrincipal())) {
            return false;
        }
        UUID uid = UUID.fromString(a.getName());
        List<String> roles = jdbc.queryForList("select role from users where id = ?", String.class, uid);
        if (roles.isEmpty()) {
            return false;
        }
        String role = roles.get(0);
        if ("ADMIN".equals(role)) {
            return true;
        }
        if (!"MODERATOR".equals(role)) {
            return false;
        }
        return permissionsOf(uid).contains(required);
    }

    public List<Permission> permissionsOf(UUID uid) {
        String cacheKey = "perm:mod:" + uid;
        try {
            String cached = redis.opsForValue().get(cacheKey);
            if (cached != null) {
                return parse(cached);
            }
        } catch (RedisSystemException e) {
            log.warn("Permission cache unavailable, reading DB");
        }
        List<String> rows = jdbc.queryForList(
                "select permission from moderator_permissions where user_id = ?", String.class, uid);
        List<Permission> perms = rows.stream().map(Permission::valueOf).toList();
        try {
            redis.opsForValue().set(cacheKey, String.join(",", rows), Duration.ofSeconds(30));
        } catch (RedisSystemException e) {
            log.warn("Permission cache write failed");
        }
        return perms;
    }

    public void evict(UUID uid) {
        try {
            redis.delete("perm:mod:" + uid);
        } catch (Exception e) {
            log.warn("Permission cache evict failed for {}", uid);
        }
    }

    private List<Permission> parse(String cached) {
        if (cached.isBlank()) {
            return List.of();
        }
        return Arrays.stream(cached.split(",")).map(Permission::valueOf).toList();
    }
}
