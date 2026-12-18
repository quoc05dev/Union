package vn.union.pulse.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.union.notification.NotificationApi;

import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class PulseListener {

    private final NotificationApi notifications;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onComment(CommentCreatedEvent e) {
        if (e.postAuthorId().equals(e.commentAuthorId())) {
            return;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("postId", e.postId());
        if (e.anonymous()) {
            payload.put("aliasDisplay", e.aliasDisplay());
            notifications.notify(e.postAuthorId(), null, "POST_COMMENT", payload);
        } else {
            notifications.notify(e.postAuthorId(), e.commentAuthorId(), "POST_COMMENT", payload);
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onItsMe(PulseService.ItsMeEvent e) {
        if (e.authorId().equals(e.claimantId())) {
            return;
        }
        notifications.notify(e.authorId(), e.claimantId(), "ITS_ME",
                Map.of("postId", e.postId(), "claimId", e.claimId()));
    }
}
