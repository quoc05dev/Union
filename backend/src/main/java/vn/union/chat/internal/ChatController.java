package vn.union.chat.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.ApiResponse;
import vn.union.common.CurrentUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@PreAuthorize("@guard.hasActiveProfile()")
public class ChatController {

    private final ChatService chat;

    public record ReadRequest(long lastMessageId) {
    }

    @GetMapping("/conversations")
    public ApiResponse<List<Map<String, Object>>> conversations() {
        return ApiResponse.ok(chat.conversations(CurrentUser.id()));
    }

    @GetMapping("/conversations/{id}/messages")
    public ApiResponse<List<Map<String, Object>>> messages(@PathVariable UUID id,
                                                           @RequestParam(required = false) Long before,
                                                           @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(chat.messages(CurrentUser.id(), id, before, limit));
    }

    @PostMapping("/conversations/{id}/read")
    public ApiResponse<Void> read(@PathVariable UUID id, @RequestBody ReadRequest req) {
        chat.read(CurrentUser.id(), id, req.lastMessageId());
        return ApiResponse.ok(null);
    }
}
