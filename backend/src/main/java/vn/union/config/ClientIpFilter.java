package vn.union.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@Order(1)
@RequiredArgsConstructor
public class ClientIpFilter extends OncePerRequestFilter {

    public static final String ATTR_CLIENT_IP = "union.clientIp";

    private final UnionProperties props;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String ip = req.getRemoteAddr();
        String ssrToken = req.getHeader("X-SSR-Token");
        String clientIp = req.getHeader("X-Client-IP");
        if (ssrToken != null && clientIp != null && ssrToken.equals(props.getSsr().getToken())) {
            ip = clientIp;
        }
        req.setAttribute(ATTR_CLIENT_IP, ip);
        final String resolved = ip;
        chain.doFilter(new HttpServletRequestWrapper(req) {
            @Override
            public String getRemoteAddr() {
                return resolved;
            }
        }, res);
    }
}
