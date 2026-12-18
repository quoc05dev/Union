package vn.union.connect.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.union.notification.NotificationApi;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class MatchListener {

    private final NotificationApi notifications;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMatch(MatchCreatedEvent e) {
        if ("REVEAL".equals(e.source())) {
            notifications.notify(e.userA(), e.userB(), "PHOTO_REVEALED", Map.of("matchId", e.matchId()));
            notifications.notify(e.userB(), e.userA(), "PHOTO_REVEALED", Map.of("matchId", e.matchId()));
            return;
        }
        Map<String, Object> payload = Map.of("matchId", e.matchId(), "conversationId", e.conversationId(), "mode", e.mode());
        notifications.notify(e.userA(), e.userB(), "NEW_MATCH", payload);
        notifications.notify(e.userB(), e.userA(), "NEW_MATCH", payload);
    }
}
