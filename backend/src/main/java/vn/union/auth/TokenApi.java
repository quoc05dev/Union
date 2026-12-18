package vn.union.auth;

import java.time.Instant;
import java.util.UUID;

public interface TokenApi {

    TokenClaims parse(String accessToken);

    record TokenClaims(UUID userId, String role, Instant expiresAt) {
    }
}
