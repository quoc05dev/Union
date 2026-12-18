package vn.union.chat;

import java.util.UUID;

public interface ChatApi {

    UUID createForMatch(UUID matchId, UUID userA, UUID userB);
}
