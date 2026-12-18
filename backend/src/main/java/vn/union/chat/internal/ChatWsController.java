package vn.union.chat.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class ChatWsController {

    private final ChatService chat;

    public record SendRequest(UUID conversationId, UUID clientMsgId, String content) {
    }

    @MessageMapping("/chat.send")
    public void send(@Payload SendRequest req, Principal principal) {
        chat.send(UUID.fromString(principal.getName()), req.conversationId(), req.clientMsgId(), req.content());
    }
}
