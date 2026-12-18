package vn.union.crush.internal;

import java.util.UUID;

public record CrushMatchedEvent(UUID fromUser, UUID targetUser, UUID matchId, UUID conversationId) {
}
