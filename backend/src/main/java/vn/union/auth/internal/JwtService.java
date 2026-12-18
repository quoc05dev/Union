package vn.union.auth.internal;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vn.union.auth.TokenApi;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.UnionProperties;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class JwtService implements TokenApi {

    private final UnionProperties props;

    private SecretKey key() {
        return Keys.hmacShaKeyFor(props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8));
    }

    public String createAccessToken(UUID userId, String role) {
        Instant exp = Instant.now().plusSeconds(props.getJwt().getAccessTtlMinutes() * 60L);
        return Jwts.builder()
                .subject(userId.toString())
                .claim("role", role)
                .expiration(Date.from(exp))
                .signWith(key())
                .compact();
    }

    @Override
    public TokenClaims parse(String accessToken) {
        try {
            var claims = Jwts.parser().verifyWith(key()).build()
                    .parseSignedClaims(accessToken).getPayload();
            return new TokenClaims(UUID.fromString(claims.getSubject()),
                    claims.get("role", String.class), claims.getExpiration().toInstant());
        } catch (Exception e) {
            throw AppException.of(ErrorCode.UNAUTHORIZED, "Invalid or expired token");
        }
    }
}
