package vn.union.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimiter {

    private static final DefaultRedisScript<Long> INCR_EXPIRE = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]); if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end; return n",
            Long.class);

    private final StringRedisTemplate redis;

    public boolean allow(String key, int max, Duration ttl) {
        long n = incr(key, ttl);
        // shortcut: fail-open (n < 0) when Redis is full/down to keep API alive; upgrade to DB-backed counters if abuse appears
        return n < 0 || n <= max;
    }

    /**
     * Atomically increments key and sets TTL on first hit. Returns -1 when Redis is unavailable.
     */
    public long incr(String key, Duration ttl) {
        try {
            Long n = redis.execute(INCR_EXPIRE, List.of(key), String.valueOf(ttl.toMillis()));
            return n == null ? -1L : n;
        } catch (RedisSystemException e) {
            log.warn("Counter Redis unavailable for {}", key);
            return -1L;
        } catch (Exception e) {
            log.warn("Counter Redis error for {}: {}", key, e.getMessage());
            return -1L;
        }
    }
}
