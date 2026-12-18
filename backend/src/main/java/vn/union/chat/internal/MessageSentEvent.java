package vn.union.chat.internal;

import java.util.UUID;

public record MessageSentEvent(UUID conversationId, UUID senderId, UUID recipientId, long messageId,
                               UUID clientMsgId, String content) {
}
