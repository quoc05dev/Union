package vn.union.profile.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.ApiResponse;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.ClientIpFilter;
import vn.union.config.RateLimiter;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/waitlist")
@RequiredArgsConstructor
public class WaitlistController {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final JdbcTemplate jdbc;
    private final RateLimiter limiter;

    public record WaitlistRequest(String email) {
    }

    @PostMapping
    public ApiResponse<Void> join(@RequestBody WaitlistRequest req, HttpServletRequest http) {
        String ip = (String) http.getAttribute(ClientIpFilter.ATTR_CLIENT_IP);
        if (!limiter.allow("rl:ip:waitlist:" + ip, 5, Duration.ofHours(1))) {
            throw AppException.of(ErrorCode.RATE_LIMITED, "Too many attempts");
        }
        if (req.email() == null || !EMAIL.matcher(req.email()).matches()) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid email");
        }
        jdbc.update("insert into waitlist (email) values (?) on conflict do nothing", req.email().toLowerCase());
        return ApiResponse.ok(null);
    }

    @GetMapping("/count")
    public ApiResponse<Map<String, Object>> count() {
        Long n = jdbc.queryForObject("select count(*) from waitlist", Long.class);
        return ApiResponse.ok(Map.of("count", n == null ? 0 : n));
    }
}
