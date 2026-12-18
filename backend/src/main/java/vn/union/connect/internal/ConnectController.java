package vn.union.connect.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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
public class ConnectController {

    private final ConnectService connect;

    public record SwipeRequest(UUID targetId, String mode, String direction) {
    }

    @GetMapping("/connect/feed")
    public ApiResponse<List<Map<String, Object>>> feed(@RequestParam(defaultValue = "DATE") String mode) {
        return ApiResponse.ok(connect.feed(CurrentUser.id(), mode));
    }

    @PostMapping("/connect/swipes")
    public ApiResponse<Map<String, Object>> swipe(@RequestBody SwipeRequest req) {
        return ApiResponse.ok(connect.swipe(CurrentUser.id(), req.targetId(), req.mode(), req.direction()));
    }

    @GetMapping("/matches")
    public ApiResponse<List<Map<String, Object>>> matches() {
        return ApiResponse.ok(connect.matches(CurrentUser.id()));
    }

    @DeleteMapping("/matches/{id}")
    public ApiResponse<Void> unmatch(@PathVariable UUID id) {
        connect.unmatch(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/matches/{id}/reveal")
    public ApiResponse<Map<String, Object>> reveal(@PathVariable UUID id) {
        return ApiResponse.ok(connect.reveal(CurrentUser.id(), id));
    }
}
