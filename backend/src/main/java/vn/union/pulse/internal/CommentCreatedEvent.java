package vn.union.pulse.internal;

import java.util.UUID;

public record CommentCreatedEvent(UUID postId, UUID postAuthorId, UUID commentAuthorId, boolean anonymous, String aliasDisplay) {
}
