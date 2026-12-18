package vn.union.admin.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
public class AdminController {

    private final AdminService admin;

    public record ResolveRequest(Boolean dismissed, String action, String reason) {
    }

    public record SuspendRequest(Integer days, String reason) {
    }

    public record BanRequest(@NotBlank String reason) {
    }

    public record RoleRequest(@NotBlank String role, List<String> permissions, String reason) {
    }

    public record ReasonRequest(String reason) {
    }

    @GetMapping("/me/permissions")
    public ApiResponse<Map<String, Object>> myPermissions() {
        return ApiResponse.ok(admin.me(CurrentUser.id()));
    }

    @GetMapping("/admin/stats")
    @PreAuthorize("hasAnyRole('ADMIN','MODERATOR')")
    public ApiResponse<Map<String, Object>> stats() {
        return ApiResponse.ok(admin.stats(CurrentUser.id()));
    }

    @GetMapping("/admin/reports")
    @PreAuthorize("@perm.has('REPORT_HANDLE')")
    public ApiResponse<List<Map<String, Object>>> reports(@RequestParam(required = false) String status) {
        return ApiResponse.ok(admin.reports(CurrentUser.id(), status));
    }

    @GetMapping("/admin/reports/{id}")
    @PreAuthorize("@perm.has('REPORT_HANDLE')")
    public ApiResponse<Map<String, Object>> report(@PathVariable UUID id) {
        return ApiResponse.ok(admin.report(CurrentUser.id(), id));
    }

    @PostMapping("/admin/reports/{id}/resolve")
    @PreAuthorize("@perm.has('REPORT_HANDLE')")
    public ApiResponse<Void> resolve(@PathVariable UUID id, @RequestBody ResolveRequest req) {
        admin.resolve(CurrentUser.id(), id, Boolean.TRUE.equals(req.dismissed()), req.action(), req.reason());
        return ApiResponse.ok(null);
    }

    @GetMapping("/admin/users")
    @PreAuthorize("@perm.has('USER_SUSPEND') or @perm.has('PHOTO_REMOVE')")
    public ApiResponse<List<Map<String, Object>>> users(@RequestParam(required = false) String q) {
        return ApiResponse.ok(admin.users(CurrentUser.id(), q));
    }

    @GetMapping("/admin/users/{id}")
    @PreAuthorize("@perm.has('USER_SUSPEND') or @perm.has('PHOTO_REMOVE')")
    public ApiResponse<Map<String, Object>> user(@PathVariable UUID id) {
        return ApiResponse.ok(admin.userDetail(CurrentUser.id(), id));
    }

    @PostMapping("/admin/users/{id}/suspend")
    @PreAuthorize("@perm.has('USER_SUSPEND')")
    public ApiResponse<Void> suspend(@PathVariable UUID id, @RequestBody(required = false) SuspendRequest req) {
        admin.suspend(CurrentUser.id(), id, req != null && req.days() != null ? req.days() : 7);
        return ApiResponse.ok(null);
    }

    @PostMapping("/admin/users/{id}/unsuspend")
    @PreAuthorize("@perm.has('USER_SUSPEND')")
    public ApiResponse<Void> unsuspend(@PathVariable UUID id) {
        admin.unsuspend(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/admin/users/{id}/ban")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> ban(@PathVariable UUID id, @Valid @RequestBody BanRequest req) {
        admin.ban(CurrentUser.id(), id, req.reason());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/admin/bans/{googleSub}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> unban(@PathVariable String googleSub) {
        admin.unban(CurrentUser.id(), googleSub);
        return ApiResponse.ok(null);
    }

    @GetMapping("/admin/bans")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<Map<String, Object>>> bans() {
        return ApiResponse.ok(admin.bans(CurrentUser.id()));
    }

    @DeleteMapping("/admin/photos/{id}")
    @PreAuthorize("@perm.has('PHOTO_REMOVE')")
    public ApiResponse<Void> deletePhoto(@PathVariable UUID id) {
        admin.deletePhoto(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/admin/posts")
    @PreAuthorize("@perm.has('POST_REVIEW') or @perm.has('CONTENT_HIDE')")
    public ApiResponse<List<Map<String, Object>>> posts(@RequestParam(required = false) String status) {
        return ApiResponse.ok(admin.posts(CurrentUser.id(), status));
    }

    @PostMapping("/admin/posts/{id}/approve")
    @PreAuthorize("@perm.has('POST_REVIEW')")
    public ApiResponse<Void> approve(@PathVariable UUID id, @RequestBody(required = false) ReasonRequest req) {
        admin.approvePost(CurrentUser.id(), id, req != null ? req.reason() : null);
        return ApiResponse.ok(null);
    }

    @PostMapping("/admin/posts/{id}/reject")
    @PreAuthorize("@perm.has('POST_REVIEW')")
    public ApiResponse<Void> reject(@PathVariable UUID id, @RequestBody(required = false) ReasonRequest req) {
        admin.rejectPost(CurrentUser.id(), id, req != null ? req.reason() : null);
        return ApiResponse.ok(null);
    }

    @PostMapping("/admin/posts/{id}/hide")
    @PreAuthorize("@perm.has('CONTENT_HIDE')")
    public ApiResponse<Void> hide(@PathVariable UUID id) {
        admin.hidePost(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/admin/posts/{id}/unhide")
    @PreAuthorize("@perm.has('CONTENT_HIDE')")
    public ApiResponse<Void> unhide(@PathVariable UUID id) {
        admin.unhidePost(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/admin/comments/{id}/hide")
    @PreAuthorize("@perm.has('CONTENT_HIDE')")
    public ApiResponse<Void> hideComment(@PathVariable UUID id) {
        admin.hideComment(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/admin/moderators")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<Map<String, Object>>> moderators() {
        return ApiResponse.ok(admin.moderators(CurrentUser.id()));
    }

    @PutMapping("/admin/users/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> role(@PathVariable UUID id, @Valid @RequestBody RoleRequest req) {
        admin.changeRole(CurrentUser.id(), id, req.role(), req.permissions(), req.reason());
        return ApiResponse.ok(null);
    }

    @GetMapping("/admin/audit-logs")
    @PreAuthorize("hasAnyRole('ADMIN','MODERATOR')")
    public ApiResponse<List<AdminAuditLog>> auditLogs(@RequestParam(required = false) String action) {
        return ApiResponse.ok(admin.auditLogs(CurrentUser.id(), action));
    }
}
