package vn.union.chat.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;
import vn.union.auth.TokenApi;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

@Slf4j
@Component
@RequiredArgsConstructor
public class StompAuthInterceptor implements ChannelInterceptor {

    private final TokenApi tokens;
    private final JdbcTemplate jdbc;
    private final SessionTracker tracker;
    private final TaskScheduler scheduler;
    private final StringRedisTemplate redis;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String header = accessor.getFirstNativeHeader("Authorization");
            if (header == null || !header.startsWith("Bearer ")) {
                throw AppException.of(ErrorCode.UNAUTHORIZED, "Missing token");
            }
            TokenApi.TokenClaims claims = tokens.parse(header.substring(7));
            Integer active = jdbc.queryForObject("select count(*) from users where id = ? and status = 'ACTIVE'",
                    Integer.class, claims.userId());
            if (active == null || active == 0) {
                throw AppException.of(ErrorCode.FORBIDDEN, "Account not active");
            }
            accessor.setUser(new UsernamePasswordAuthenticationToken(claims.userId().toString(), null, List.of()));
            accessor.getSessionAttributes().put("exp", claims.expiresAt());
            String sid = accessor.getSessionId();
            ScheduledFuture<?> task = scheduler.schedule(() -> tracker.closeSession(sid), claims.expiresAt());
            tracker.register(claims.userId(), sid, task);
            presence(claims.userId());
        } else if (StompCommand.SEND.equals(accessor.getCommand()) || StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            if (!tracker.isActiveSession(accessor.getSessionId())) {
                throw AppException.of(ErrorCode.UNAUTHORIZED, "Session closed");
            }
            Object exp = accessor.getSessionAttributes() != null ? accessor.getSessionAttributes().get("exp") : null;
            if (exp instanceof Instant i && i.isBefore(Instant.now())) {
                tracker.closeSession(accessor.getSessionId());
                throw AppException.of(ErrorCode.UNAUTHORIZED, "Session expired");
            }
            if (accessor.getUser() != null) {
                presence(UUID.fromString(accessor.getUser().getName()));
            }
        }
        return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }

    private void presence(UUID uid) {
        try {
            redis.opsForValue().set("presence:" + uid, "1", Duration.ofSeconds(60));
        } catch (Exception e) {
            log.warn("Presence update failed (Redis full?)");
        }
    }
}
