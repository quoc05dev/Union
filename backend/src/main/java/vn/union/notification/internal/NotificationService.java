package vn.union.notification.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import vn.union.notification.NotificationApi;

import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService implements NotificationApi {

    private static final Map<String, String> PUSH_TITLES = Map.of(
            "NEW_MESSAGE", "Bạn có tin nhắn mới",
            "NEW_MATCH", "Bạn có match mới!",
            "PHOTO_REVEALED", "Ảnh hồ sơ đã được mở khóa",
            "CRUSH_RECEIVED", "Hôm nay có người tại UNETI đang crush bạn 👀",
            "CRUSH_MATCHED", "Crush của bạn cũng thích bạn!",
            "POST_COMMENT", "Bài viết của bạn có bình luận mới",
            "ITS_ME", "Có người nhận ra bạn trong bài Missed Connection");

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final SimpMessagingTemplate messaging;
    private final FcmSender fcm;

    @Override
    public void notify(UUID userId, UUID actorUserId, String type, Map<String, Object> payload) {
        try {
            PGobject json = new PGobject();
            json.setType("jsonb");
            json.setValue(mapper.writeValueAsString(payload));
            Long id = jdbc.queryForObject(
                    "insert into notifications (user_id, actor_user_id, type, payload) values (?, ?, ?, ?) returning id",
                    Long.class, userId, actorUserId, type, json);
            Map<String, Object> event = Map.of("id", id, "type", type, "payload", payload);
            messaging.convertAndSendToUser(userId.toString(), "/queue/events", event);
            String title = PUSH_TITLES.getOrDefault(type, "Union có thông báo mới");
            fcm.push(userId, title);
        } catch (Exception e) {
            log.warn("Notification delivery failed for user {}: {}", userId, e.getMessage());
        }
    }
}
