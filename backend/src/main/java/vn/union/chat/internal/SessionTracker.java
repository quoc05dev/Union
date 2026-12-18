package vn.union.chat.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

@Slf4j
@Component
public class SessionTracker {

    private final Map<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    private final Map<String, UUID> sessionToUser = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> byUser = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> expiryTasks = new ConcurrentHashMap<>();
    private final ObjectProvider<MessageChannel> clientOutboundChannel;

    public SessionTracker(@Qualifier("clientOutboundChannel") ObjectProvider<MessageChannel> clientOutboundChannel) {
        this.clientOutboundChannel = clientOutboundChannel;
    }

    public void bindSocket(WebSocketSession session) {
        sockets.put(session.getId(), session);
    }

    public void register(UUID userId, String sessionId, ScheduledFuture<?> expiryTask) {
        sessionToUser.put(sessionId, userId);
        byUser.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(sessionId);
        if (expiryTask != null) {
            ScheduledFuture<?> prev = expiryTasks.put(sessionId, expiryTask);
            if (prev != null) {
                prev.cancel(false);
            }
        }
    }

    public boolean isActiveSession(String sessionId) {
        return sessionId != null && sessionToUser.containsKey(sessionId);
    }

    public void closeSession(String sessionId) {
        if (sessionId == null) {
            return;
        }
        cleanup(sessionId);
        try {
            StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.ERROR);
            accessor.setSessionId(sessionId);
            accessor.setMessage("Session closed");
            accessor.setLeaveMutable(true);
            clientOutboundChannel.getObject().send(MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders()));
        } catch (Exception ignored) {
        }
        WebSocketSession ws = sockets.remove(sessionId);
        if (ws != null && ws.isOpen()) {
            try {
                ws.close(CloseStatus.POLICY_VIOLATION);
            } catch (Exception e) {
                log.debug("Failed closing WebSocket {}: {}", sessionId, e.getMessage());
            }
        }
    }

    public void closeUser(UUID userId) {
        Set<String> ids = byUser.remove(userId);
        if (ids != null) {
            ids.forEach(this::closeSession);
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        cleanup(event.getSessionId());
        sockets.remove(event.getSessionId());
    }

    private void cleanup(String sessionId) {
        ScheduledFuture<?> task = expiryTasks.remove(sessionId);
        if (task != null) {
            task.cancel(false);
        }
        UUID uid = sessionToUser.remove(sessionId);
        if (uid != null) {
            Set<String> set = byUser.get(uid);
            if (set != null) {
                set.remove(sessionId);
                if (set.isEmpty()) {
                    byUser.remove(uid, set);
                }
            }
        }
    }
}
