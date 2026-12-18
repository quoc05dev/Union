package vn.union.auth.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.union.auth.TokenApi;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final TokenApi tokens;
    private final UserRepository users;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            TokenApi.TokenClaims claims = null;
            try {
                claims = tokens.parse(header.substring(7));
            } catch (Exception ignored) {
                SecurityContextHolder.clearContext();
            }
            if (claims != null) {
                User user = users.findById(claims.userId()).orElse(null);
                if (user != null && !"PENDING_DELETION".equals(user.getStatus())) {
                    if ("SUSPENDED".equals(user.getStatus())) {
                        if (user.getSuspendedUntil() != null && user.getSuspendedUntil().isBefore(Instant.now())) {
                            users.reactivate(user.getId());
                            user.setStatus("ACTIVE");
                        } else if (!isAllowedWhileSuspended(req)) {
                            res.setStatus(403);
                            res.setContentType("application/json;charset=UTF-8");
                            res.getWriter().write("{\"ok\":false,\"code\":\"FORBIDDEN\",\"message\":\"Account suspended\"}");
                            return;
                        }
                    }
                    var auth = new UsernamePasswordAuthenticationToken(claims.userId().toString(), null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            }
        }
        chain.doFilter(req, res);
    }

    private boolean isAllowedWhileSuspended(HttpServletRequest req) {
        String uri = req.getRequestURI();
        String method = req.getMethod();
        return ("DELETE".equalsIgnoreCase(method) && "/me".equals(uri))
                || ("POST".equalsIgnoreCase(method) && "/auth/logout".equals(uri));
    }
}
