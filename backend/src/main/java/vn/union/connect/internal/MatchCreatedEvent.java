package vn.union.connect.internal;

import java.util.UUID;

public record MatchCreatedEvent(UUID matchId, UUID conversationId, UUID userA, UUID userB, String mode, String source) {
}
