package vn.union.chat.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.chat.ChatApi;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.safety.SafetyApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService implements ChatApi {

    private final JdbcTemplate jdbc;
    private final SafetyApi safety;
    private final ApplicationEventPublisher events;

    @Override
    @Transactional
    public UUID createForMatch(UUID matchId, UUID userA, UUID userB) {
        List<UUID> existing = jdbc.queryForList("select id from conversations where match_id = ?", UUID.class, matchId);
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        UUID convId = UUID.randomUUID();
        jdbc.update("insert into conversations (id, type, match_id) values (?, 'DIRECT', ?)", convId, matchId);
        jdbc.update("insert into conversation_members (conversation_id, user_id) values (?, ?), (?, ?)",
                convId, userA, convId, userB);
        jdbc.update("insert into messages (conversation_id, type, content) values (?, 'SYSTEM', 'Hai bạn đã match — hãy gửi lời chào đầu tiên!')", convId);
        return convId;
    }

    @Transactional
    public Map<String, Object> send(UUID sender, UUID conversationId, UUID clientMsgId, String content) {
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Message 1-2000 chars");
        }
        UUID recipient = activeMemberAndMatchCheck(sender, conversationId);
        jdbc.update("insert into messages (conversation_id, sender_id, client_msg_id, type, content) " +
                        "values (?, ?, ?, 'TEXT', ?) on conflict (sender_id, client_msg_id) do nothing",
                conversationId, sender, clientMsgId, content);
        Long id = jdbc.queryForObject("select id from messages where sender_id = ? and client_msg_id = ?",
                Long.class, sender, clientMsgId);
        jdbc.update("update conversations set last_message_at = now() where id = ?", conversationId);
        jdbc.update("update conversation_members set last_read_message_id = ? where conversation_id = ? and user_id = ?",
                id, conversationId, sender);
        events.publishEvent(new MessageSentEvent(conversationId, sender, recipient, id, clientMsgId, content));
        return Map.of("id", id, "clientMsgId", clientMsgId, "conversationId", conversationId);
    }

    private UUID activeMemberAndMatchCheck(UUID uid, UUID conversationId) {
        List<UUID> members = jdbc.queryForList(
                "select user_id from conversation_members where conversation_id = ? and left_at is null", UUID.class, conversationId);
        if (!members.contains(uid)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Not a member");
        }
        Integer active = jdbc.queryForObject("select count(*) from users where id = ? and status = 'ACTIVE'", Integer.class, uid);
        if (active == null || active == 0) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Account not active");
        }
        UUID other = members.stream().filter(m -> !m.equals(uid)).findFirst()
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "No recipient"));
        if (safety.blockedBetween(uid, other)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Blocked");
        }
        Integer matchActive = jdbc.queryForObject(
                "select count(*) from conversations c join matches m on m.id = c.match_id " +
                        "where c.id = ? and m.status = 'ACTIVE'", Integer.class, conversationId);
        if (matchActive == null || matchActive == 0) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Match is not active");
        }
        return other;
    }

    public List<Map<String, Object>> conversations(UUID me) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select c.id, c.last_message_at, cm.last_read_message_id, om.user_id as other_id " +
                        "from conversations c " +
                        "join matches m on m.id = c.match_id and m.status = 'ACTIVE' " +
                        "join conversation_members cm on cm.conversation_id = c.id and cm.user_id = ? and cm.left_at is null " +
                        "join conversation_members om on om.conversation_id = c.id and om.user_id <> ? and om.left_at is null " +
                        "join users ou on ou.id = om.user_id and ou.status = 'ACTIVE' " +
                        "where not exists(select 1 from blocks b where (b.blocker_id = ? and b.blocked_id = om.user_id) " +
                        "or (b.blocker_id = om.user_id and b.blocked_id = ?)) " +
                        "order by c.last_message_at desc nulls last limit 100",
                me, me, me, me);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            UUID other = (UUID) row.get("other_id");
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("other", jdbc.queryForList(
                    "select p.user_id, p.display_name, p.blind_mode from profiles p where p.user_id = ?", other));
            item.put("lastMessage", jdbc.queryForList(
                    "select id, sender_id, type, content, created_at from messages where conversation_id = ? " +
                            "order by id desc limit 1", row.get("id")));
            item.put("unread", jdbc.queryForObject(
                    "select count(*) from messages where conversation_id = ? and id > coalesce(?::bigint, 0) and sender_id <> ?",
                    Integer.class, row.get("id"), row.get("last_read_message_id"), me));
            out.add(item);
        }
        return out;
    }

    public List<Map<String, Object>> messages(UUID me, UUID conversationId, Long before, int limit) {
        activeMemberAndMatchCheck(me, conversationId);
        int capped = Math.min(Math.max(limit, 1), 50);
        List<Map<String, Object>> rows = before == null
                ? jdbc.queryForList("select id, sender_id, type, content, created_at from messages " +
                        "where conversation_id = ? and deleted_at is null order by id desc limit ?", conversationId, capped)
                : jdbc.queryForList("select id, sender_id, type, content, created_at from messages " +
                        "where conversation_id = ? and id < ? and deleted_at is null order by id desc limit ?", conversationId, before, capped);
        List<Map<String, Object>> asc = new ArrayList<>(rows);
        java.util.Collections.reverse(asc);
        return asc;
    }

    @Transactional
    public void read(UUID me, UUID conversationId, long lastMessageId) {
        activeMemberAndMatchCheck(me, conversationId);
        jdbc.update("update conversation_members set last_read_message_id = ? where conversation_id = ? and user_id = ?",
                lastMessageId, conversationId, me);
    }
}
