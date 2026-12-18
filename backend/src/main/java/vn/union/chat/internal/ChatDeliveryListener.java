package vn.union.chat.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.union.notification.NotificationApi;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class ChatDeliveryListener {

    private final SimpMessagingTemplate messaging;
    private final SimpUserRegistry users;
    private final NotificationApi notifications;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMessage(MessageSentEvent e) {
        Map<String, Object> msg = Map.of(
                "id", e.messageId(), "conversationId", e.conversationId(),
                "senderId", e.senderId(), "clientMsgId", e.clientMsgId(),
                "type", "TEXT", "content", e.content());
        messaging.convertAndSendToUser(e.senderId().toString(), "/queue/ack", msg);
        if (users.getUser(e.recipientId().toString()) != null) {
            messaging.convertAndSendToUser(e.recipientId().toString(), "/queue/messages", msg);
        } else {
            notifications.notify(e.recipientId(), e.senderId(), "NEW_MESSAGE",
                    Map.of("conversationId", e.conversationId()));
        }
    }
}
