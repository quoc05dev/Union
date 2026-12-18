package vn.union.auth.internal;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.ApiResponse;
import vn.union.common.CurrentUser;
import vn.union.config.RateLimiter;

import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    public static final String REFRESH_COOKIE = "union_rt";

    private final AuthService auth;
    private final RateLimiter limiter;
    private final vn.union.config.UnionProperties props;

    public record GoogleLoginRequest(String idToken, String googleSub, String email, Boolean consent,
                                     String privacyVersion, String deviceInfo, String devRole) {
    }

    public record RefreshRequest(String refreshToken, String deviceToken) {
    }

    @PostMapping("/google")
    public ApiResponse<AuthService.LoginResult> google(@RequestBody GoogleLoginRequest req,
                                                       HttpServletRequest http, HttpServletResponse res) {
        AuthService.LoginResult result = login(req, http);
        res.addHeader("Set-Cookie", refreshCookie(result.tokens().refreshToken(),
                Duration.ofDays(30)).toString());
        return ApiResponse.ok(result);
    }

    /** Đăng nhập riêng cho khu quản trị: chỉ tài khoản ADMIN được cấp phiên. */
    @PostMapping("/loginadmin")
    public ApiResponse<AuthService.LoginResult> loginAdmin(@RequestBody GoogleLoginRequest req,
                                                           HttpServletRequest http, HttpServletResponse res) {
        AuthService.LoginResult result = login(req, http);
        if (!"ADMIN".equals(result.role())) {
            auth.logout(result.userId(), result.tokens().refreshToken(), null);
            throw vn.union.common.AppException.of(vn.union.common.ErrorCode.FORBIDDEN,
                    "Tài khoản này không có quyền quản trị");
        }
        res.addHeader("Set-Cookie", refreshCookie(result.tokens().refreshToken(),
                Duration.ofDays(30)).toString());
        return ApiResponse.ok(result);
    }

    private AuthService.LoginResult login(GoogleLoginRequest req, HttpServletRequest http) {
        String ip = (String) http.getAttribute(vn.union.config.ClientIpFilter.ATTR_CLIENT_IP);
        if (!limiter.allow("rl:ip:auth:" + ip, 20, Duration.ofMinutes(15))) {
            throw vn.union.common.AppException.of(vn.union.common.ErrorCode.RATE_LIMITED, "Too many attempts");
        }
        return auth.login(req.idToken(), req.googleSub(), req.email(),
                Boolean.TRUE.equals(req.consent()), req.privacyVersion(), req.deviceInfo(), req.devRole());
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthService.TokenPair> refresh(@RequestBody(required = false) RefreshRequest req,
                                                      HttpServletRequest http, HttpServletResponse res) {
        String token = req != null && req.refreshToken() != null ? req.refreshToken() : cookie(http);
        if (token == null) {
            throw vn.union.common.AppException.of(vn.union.common.ErrorCode.UNAUTHORIZED, "No refresh token");
        }
        AuthService.TokenPair pair = auth.refresh(token);
        res.addHeader("Set-Cookie", refreshCookie(pair.refreshToken(), Duration.ofDays(30)).toString());
        return ApiResponse.ok(pair);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@RequestBody(required = false) RefreshRequest req, HttpServletRequest http,
                                    HttpServletResponse res) {
        UUID uid = CurrentUser.idOrNull();
        String token = req != null && req.refreshToken() != null ? req.refreshToken() : cookie(http);
        auth.logout(uid, token, req != null ? req.deviceToken() : null);
        res.addHeader("Set-Cookie", refreshCookie("", Duration.ZERO).toString());
        return ApiResponse.ok(null);
    }

    private String cookie(HttpServletRequest http) {
        if (http.getCookies() == null) {
            return null;
        }
        for (Cookie c : http.getCookies()) {
            if (REFRESH_COOKIE.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    private ResponseCookie refreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true).secure(props.getAuth().isCookieSecure()).sameSite("Lax").path("/auth")
                .maxAge(maxAge).build();
    }
}
