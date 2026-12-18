package vn.union.connect;

import java.util.UUID;

public interface ConnectApi {

    MatchResult createMatch(UUID a, UUID b, String mode, String source);

    record MatchResult(UUID matchId, UUID conversationId, boolean created) {
    }
}
