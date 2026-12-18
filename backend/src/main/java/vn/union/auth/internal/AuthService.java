package vn.union.auth.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.UnionProperties;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final Duration GRACE = Duration.ofSeconds(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final JwtService jwt;
    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final UnionProperties props;

    public record TokenPair(String accessToken, String refreshToken) {
    }

    public record LoginResult(TokenPair tokens, UUID userId, String role, boolean profileComplete,
                              List<String> permissions) {
    }

    @Transactional
    public LoginResult login(String idToken, String stubSub, String stubEmail, boolean consent,
                             String privacyVersion, String deviceInfo, String devRole) {
        String sub;
        String email;
        if (props.getAuth().isDevMode()) {
            // shortcut: dev stub login until GoogleIdTokenVerifier is wired (registration deferred by request)
            if (stubSub == null || stubEmail == null) {
                throw AppException.of(ErrorCode.BAD_REQUEST, "dev-mode requires googleSub and email");
            }
            sub = stubSub;
            email = stubEmail;
        } else {
            throw AppException.of(ErrorCode.SERVICE_UNAVAILABLE, "Google Sign-In verification not configured yet");
        }

        Integer banned = jdbc.queryForObject(
                "select count(*) from banned_accounts where google_sub = ?", Integer.class, sub);
        if (banned != null && banned > 0) {
            throw AppException.of(ErrorCode.BANNED, "Account banned");
        }

        User user = users.findByGoogleSub(sub).orElse(null);
        if (user == null) {
            if (!consent) {
                throw AppException.of(ErrorCode.BAD_REQUEST, "Privacy policy consent required");
            }
            user = new User();
            user.setId(UUID.randomUUID());
            user.setGoogleSub(sub);
            user.setEmail(email);
            user.setRole(devRole != null && props.getAuth().isDevMode() ? devRole : "USER");
            user.setStatus("ACTIVE");
            user.setConsentedAt(Instant.now());
            user.setPrivacyVersion(privacyVersion != null ? privacyVersion : props.getPrivacyVersion());
            users.save(user);
        } else {
            if ("PENDING_DELETION".equals(user.getStatus())) {
                throw AppException.of(ErrorCode.FORBIDDEN, "Account pending deletion");
            }
            if ("SUSPENDED".equals(user.getStatus())) {
                if (user.getSuspendedUntil() != null && user.getSuspendedUntil().isAfter(Instant.now())) {
                    throw AppException.of(ErrorCode.FORBIDDEN, "Account suspended until " + user.getSuspendedUntil());
                }
                users.reactivate(user.getId());
                user.setStatus("ACTIVE");
            }
            jdbc.update("update users set inactivity_notice_at = null where id = ? and inactivity_notice_at is not null",
                    user.getId());
            if (props.getAuth().isDevMode() && devRole != null && !devRole.equals(user.getRole())) {
                user.setRole(devRole);
                users.save(user);
            }
        }

        TokenPair pair = issuePair(user, UUID.randomUUID(), deviceInfo);
        boolean complete = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from profiles p where p.user_id = ? " +
                        "and exists(select 1 from profile_photos ph where ph.user_id = p.user_id and ph.status = 'ACTIVE'))",
                Boolean.class, user.getId()));
        List<String> permissions = "ADMIN".equals(user.getRole())
                ? java.util.Arrays.stream(vn.union.admin.Permission.values()).map(Enum::name).toList()
                : "MODERATOR".equals(user.getRole())
                ? jdbc.queryForList("select permission from moderator_permissions where user_id = ?", String.class, user.getId())
                : List.of();
        return new LoginResult(pair, user.getId(), user.getRole(), complete, permissions);
    }

    @Transactional(noRollbackFor = AppException.class)
    public TokenPair refresh(String rawToken) {
        String hash = sha256(rawToken);
        RefreshToken old = refreshTokens.findByTokenHash(hash)
                .orElseThrow(() -> AppException.of(ErrorCode.UNAUTHORIZED, "Invalid refresh token"));
        if (old.getExpiresAt().isBefore(Instant.now())) {
            throw AppException.of(ErrorCode.UNAUTHORIZED, "Refresh token expired");
        }
        if (old.getRevokedAt() != null) {
            boolean withinGrace = Duration.between(old.getRevokedAt(), Instant.now()).compareTo(GRACE) <= 0;
            if (withinGrace) {
                String cached = graceGet(hash);
                if (cached != null) {
                    try {
                        return mapper.readValue(cached, TokenPair.class);
                    } catch (Exception ignored) {
                    }
                }
            }
            // no grace cache (Redis down or true reuse): revoke the whole family; affected tabs must log in again
            refreshTokens.revokeFamily(old.getFamilyId(), Instant.now());
            throw AppException.of(ErrorCode.UNAUTHORIZED, "Refresh token reuse detected");
        }
        User user = users.findById(old.getUserId())
                .orElseThrow(() -> AppException.of(ErrorCode.UNAUTHORIZED, "User gone"));
        if (!"ACTIVE".equals(user.getStatus())) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Account not active");
        }
        old.setRevokedAt(Instant.now());
        refreshTokens.save(old);
        TokenPair pair = issuePair(user, old.getFamilyId(), old.getDeviceInfo());
        gracePut(hash, pair);
        return pair;
    }

    @Transactional
    public void logout(UUID userId, String rawToken, String deviceToken) {
        UUID resolvedUser = userId;
        if (rawToken != null && !rawToken.isBlank()) {
            RefreshToken found = refreshTokens.findByTokenHash(sha256(rawToken)).orElse(null);
            if (found != null) {
                found.setRevokedAt(Instant.now());
                refreshTokens.save(found);
                if (resolvedUser == null) {
                    resolvedUser = found.getUserId();
                }
            }
        }
        if (deviceToken != null && resolvedUser != null) {
            jdbc.update("delete from device_tokens where token = ? and user_id = ?", deviceToken, resolvedUser);
        }
    }

    @Transactional
    public void revokeAll(UUID userId) {
        refreshTokens.revokeAllForUser(userId, Instant.now());
    }

    private TokenPair issuePair(User user, UUID familyId, String deviceInfo) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        RefreshToken rt = new RefreshToken();
        rt.setId(UUID.randomUUID());
        rt.setUserId(user.getId());
        rt.setFamilyId(familyId);
        rt.setTokenHash(sha256(refresh));
        rt.setDeviceInfo(deviceInfo);
        rt.setExpiresAt(Instant.now().plus(Duration.ofDays(props.getJwt().getRefreshTtlDays())));
        refreshTokens.save(rt);
        return new TokenPair(jwt.createAccessToken(user.getId(), user.getRole()), refresh);
    }

    private void gracePut(String hash, TokenPair pair) {
        try {
            redis.opsForValue().set("rt:grace:" + hash, mapper.writeValueAsString(pair), GRACE);
        } catch (RedisSystemException e) {
            log.warn("Redis unavailable, refresh grace cache skipped");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String graceGet(String hash) {
        try {
            return redis.opsForValue().get("rt:grace:" + hash);
        } catch (RedisSystemException e) {
            return null;
        }
    }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
