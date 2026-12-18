package vn.union.notification.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.util.Set;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class NotificationController {

    private final JdbcTemplate jdbc;
    private final DeviceTokenRepository devices;

    public record DeviceRequest(String token, String platform) {
    }

    @GetMapping("/notifications")
    public ApiResponse<List<Map<String, Object>>> list(@RequestParam(required = false) Long before,
                                                       @RequestParam(defaultValue = "30") int limit) {
        UUID me = CurrentUser.id();
        int capped = Math.min(Math.max(limit, 1), 50);
        List<Map<String, Object>> rows = before == null
                ? jdbc.queryForList("select id, type, payload, read_at, created_at from notifications " +
                        "where user_id = ? order by id desc limit ?", me, capped)
                : jdbc.queryForList("select id, type, payload, read_at, created_at from notifications " +
                        "where user_id = ? and id < ? order by id desc limit ?", me, before, capped);
        return ApiResponse.ok(rows);
    }

    @PostMapping("/notifications/read-all")
    public ApiResponse<Void> readAll() {
        jdbc.update("update notifications set read_at = now() where user_id = ? and read_at is null", CurrentUser.id());
        return ApiResponse.ok(null);
    }

    @PostMapping("/devices")
    public ApiResponse<Void> register(@RequestBody DeviceRequest req) {
        if (req.token() == null || req.token().isBlank() || !Set.of("WEB", "ANDROID", "IOS").contains(req.platform())) {
            throw vn.union.common.AppException.of(vn.union.common.ErrorCode.BAD_REQUEST, "Invalid device token");
        }
        DeviceToken t = new DeviceToken();
        t.setToken(req.token());
        t.setUserId(CurrentUser.id());
        t.setPlatform(req.platform());
        devices.save(t);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/devices/{token}")
    public ApiResponse<Void> remove(@PathVariable String token) {
        jdbc.update("delete from device_tokens where token = ? and user_id = ?", token, CurrentUser.id());
        return ApiResponse.ok(null);
    }
}
