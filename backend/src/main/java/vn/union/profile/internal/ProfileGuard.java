package vn.union.profile.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component("guard")
@RequiredArgsConstructor
public class ProfileGuard {

    private final JdbcTemplate jdbc;

    public boolean hasActiveProfile() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || "anonymousUser".equals(a.getPrincipal())) {
            return false;
        }
        UUID uid = UUID.fromString(a.getName());
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from users u join profiles p on p.user_id = u.id " +
                        "where u.id = ? and u.status = 'ACTIVE' " +
                        "and exists(select 1 from profile_photos ph where ph.user_id = u.id and ph.status = 'ACTIVE'))",
                Boolean.class, uid));
    }
}
