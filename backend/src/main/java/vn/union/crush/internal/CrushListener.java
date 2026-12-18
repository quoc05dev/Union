package vn.union.crush.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.union.notification.NotificationApi;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class CrushListener {

    private final NotificationApi notifications;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMatched(CrushMatchedEvent e) {
        Map<String, Object> payload = Map.of("matchId", e.matchId(), "conversationId", e.conversationId());
        notifications.notify(e.fromUser(), e.targetUser(), "CRUSH_MATCHED", payload);
        notifications.notify(e.targetUser(), e.fromUser(), "CRUSH_MATCHED", payload);
    }
}
