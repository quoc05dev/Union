package vn.union.crush.internal;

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
import vn.union.config.UnionProperties;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@PreAuthorize("@guard.hasActiveProfile()")
public class CrushController {

    private final CrushService crush;
    private final UnionProperties props;

    public record CrushRequest(UUID targetUserId) {
    }

    @GetMapping("/crushes/search")
    public ApiResponse<List<Map<String, Object>>> search(@RequestParam(required = false) String q,
                                                         @RequestParam(required = false) Short faculty,
                                                         @RequestParam(required = false) String cohort) {
        return ApiResponse.ok(crush.search(CurrentUser.id(), q, faculty, cohort));
    }

    @PostMapping("/crushes")
    public ApiResponse<Map<String, Object>> create(@RequestBody CrushRequest req) {
        return ApiResponse.ok(crush.create(CurrentUser.id(), req.targetUserId()));
    }

    @GetMapping("/crushes/mine")
    public ApiResponse<List<Map<String, Object>>> mine() {
        return ApiResponse.ok(crush.mine(CurrentUser.id()));
    }

    @DeleteMapping("/crushes/{id}")
    public ApiResponse<Void> cancel(@PathVariable UUID id) {
        crush.cancel(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/crushes/received/hints")
    public ApiResponse<Map<String, Object>> hints() {
        return ApiResponse.ok(crush.hints(CurrentUser.id()));
    }

    @GetMapping("/crushes/invite-link")
    public ApiResponse<Map<String, Object>> inviteLink() {
        String base = props.getCors().getAllowedOrigins().split(",")[0];
        return ApiResponse.ok(crush.inviteLink(CurrentUser.id(), base));
    }
}
