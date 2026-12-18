package vn.union.profile.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.ApiResponse;
import vn.union.common.CurrentUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profile;

    public record PhotoRequest(String tmpKey) {
    }

    public record OrderRequest(List<UUID> ids) {
    }

    public record InterestsRequest(List<Short> ids) {
    }

    @GetMapping("/catalog")
    public ApiResponse<Map<String, Object>> catalog() {
        return ApiResponse.ok(profile.catalog());
    }

    @GetMapping("/me/profile")
    public ApiResponse<Map<String, Object>> me() {
        return ApiResponse.ok(profile.getMe(CurrentUser.id()));
    }

    @PutMapping("/me/profile")
    public ApiResponse<Map<String, Object>> updateMe(@RequestBody ProfileService.ProfileRequest req) {
        return ApiResponse.ok(profile.updateMe(CurrentUser.id(), req));
    }

    @PostMapping("/me/photos")
    public ApiResponse<Map<String, Object>> addPhoto(@RequestBody PhotoRequest req) {
        return ApiResponse.ok(profile.addPhoto(CurrentUser.id(), req.tmpKey()));
    }

    @PutMapping("/me/photos/order")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Void> order(@RequestBody OrderRequest req) {
        profile.reorderPhotos(CurrentUser.id(), req.ids());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/me/photos/{id}")
    public ApiResponse<Void> deletePhoto(@PathVariable UUID id) {
        profile.deletePhoto(CurrentUser.id(), id);
        return ApiResponse.ok(null);
    }

    @PutMapping("/me/modes/{mode}")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Void> mode(@PathVariable String mode, @RequestBody ProfileService.ModeRequest req) {
        profile.putMode(CurrentUser.id(), mode, req);
        return ApiResponse.ok(null);
    }

    @PutMapping("/me/interests")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Void> interests(@RequestBody InterestsRequest req) {
        profile.putInterests(CurrentUser.id(), req.ids());
        return ApiResponse.ok(null);
    }

    @GetMapping("/users/{id}")
    @PreAuthorize("@guard.hasActiveProfile()")
    public ApiResponse<Map<String, Object>> user(@PathVariable UUID id) {
        return ApiResponse.ok(profile.getUser(CurrentUser.id(), id));
    }
}
