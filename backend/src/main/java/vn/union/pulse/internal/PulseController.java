package vn.union.pulse.internal;

import jakarta.servlet.http.HttpServletResponse;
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
public class PulseController {

    private final PulseService pulse;

    public record CommentRequest(String content, Boolean anonymous, UUID parentId) {
    }

    public record ReactionRequest(String type) {
    }

    public record ItsMeRequest(String message) {
    }

    @GetMapping("/posts")
    public ApiResponse<List<Map<String, Object>>> feed(@RequestParam(required = false) String campus,
                                                       @RequestParam(required = false) String type,
                                                       @RequestParam(required = false) String cursor,
                                                       @RequestParam(defaultValue = "20") int limit,
                                                       HttpServletResponse res) {
        res.setHeader("X-Robots-Tag", "noindex, nofollow");
        return ApiResponse.ok(pulse.feed(CurrentUser.idOrNull(), campus, type, cursor, limit));
    }

    @GetMapping("/posts/{id}")
    public ApiResponse<Map<String, Object>> post(@PathVariable UUID id, HttpServletResponse res) {
        res.setHeader("X-Robots-Tag", "noindex, nofollow");
        return ApiResponse.ok(pulse.getPost(CurrentUser.idOrNull(), id));
    }

    @PostMapping("/posts")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, Object>> create(@RequestBody PulseService.PostRequest req) {
        return ApiResponse.ok(pulse.createPost(CurrentUser.id(), req));
    }

    @PostMapping("/posts/{id}/reactions")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, Object>> react(@PathVariable UUID id, @RequestBody(required = false) ReactionRequest req) {
        return ApiResponse.ok(pulse.react(CurrentUser.id(), id, req != null ? req.type() : null));
    }

    @GetMapping("/posts/{id}/comments")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<List<Map<String, Object>>> comments(@PathVariable UUID id) {
        return ApiResponse.ok(pulse.comments(CurrentUser.id(), id));
    }

    @PostMapping("/posts/{id}/comments")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, Object>> comment(@PathVariable UUID id, @RequestBody CommentRequest req) {
        return ApiResponse.ok(pulse.addComment(CurrentUser.id(), id, req.content(),
                Boolean.TRUE.equals(req.anonymous()), req.parentId()));
    }

    @PostMapping("/posts/{id}/its-me")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, Object>> itsMe(@PathVariable UUID id, @RequestBody(required = false) ItsMeRequest req) {
        return ApiResponse.ok(pulse.itsMe(CurrentUser.id(), id, req != null ? req.message() : null));
    }

    @PostMapping("/posts/{id}/its-me/{claimId}/approve")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, Object>> approve(@PathVariable UUID id, @PathVariable UUID claimId) {
        return ApiResponse.ok(pulse.approveItsMe(CurrentUser.id(), id, claimId));
    }
}
