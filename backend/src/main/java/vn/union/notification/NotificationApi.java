package vn.union.notification;

import java.util.Map;
import java.util.UUID;

public interface NotificationApi {

    void notify(UUID userId, UUID actorUserId, String type, Map<String, Object> payload);
}
