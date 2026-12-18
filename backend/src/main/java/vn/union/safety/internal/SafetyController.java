package vn.union.safety.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.ApiResponse;
import vn.union.common.CurrentUser;
import vn.union.safety.SafetyApi;

import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class SafetyController {

    private final SafetyApi safety;

    public record BlockRequest(@NotNull UUID userId) {
    }

    public record ReportRequest(@NotBlank String targetType, @NotBlank String targetId,
                                @NotBlank String reason, String detail) {
    }

    @PostMapping("/blocks")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Void> block(@Valid @RequestBody BlockRequest req) {
        safety.block(CurrentUser.id(), req.userId());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/blocks/{userId}")
    public ApiResponse<Void> unblock(@PathVariable UUID userId) {
        safety.unblock(CurrentUser.id(), userId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/reports")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, UUID>> report(@Valid @RequestBody ReportRequest req) {
        UUID id = safety.report(CurrentUser.id(), req.targetType(), req.targetId(), req.reason(), req.detail());
        return ApiResponse.ok(Map.of("reportId", id));
    }

    @DeleteMapping("/me")
    public ApiResponse<Void> deleteMe() {
        safety.deleteAccount(CurrentUser.id());
        return ApiResponse.ok(null);
    }
}
