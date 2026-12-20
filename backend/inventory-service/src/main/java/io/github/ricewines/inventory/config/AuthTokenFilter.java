package io.github.ricewines.inventory.config;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.service.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 从 X-Auth-Token 解析用户并设置安全上下文；
 * 若未提供 Token 但提供了 X-Device-Id 且设备可信，则自动完成设备登录。
 */
@Component
public class AuthTokenFilter extends OncePerRequestFilter {
    private final AuthService authService;

    public AuthTokenFilter(AuthService authService) {
        this.authService = authService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String p = request.getRequestURI();
        return p.equals("/api/auth/login")
                || p.equals("/api/auth/register")
                || p.equals("/api/auth/device-login")
                || p.startsWith("/h2-console/")
                || p.startsWith("/actuator/")
                || p.equals("/error");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            String username = null;
            String token = request.getHeader("X-Auth-Token");
            if (token != null && !token.isBlank()) {
                username = authService.resolve(token);
            }
            if (username == null) {
                String deviceId = request.getHeader("X-Device-Id");
                if (authService.isTrusted(deviceId)) {
                    // 设备免登录返回 SessionView POJO，直接取 username 字段
                    var session = authService.deviceLogin(
                            new io.github.ricewines.inventory.domain.Dtos.DeviceLoginInput(deviceId));
                    username = session.username();
                }
            }
            if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                var authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"));
                var authToken = new UsernamePasswordAuthenticationToken(username, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
            chain.doFilter(request, response);
        } catch (AppError e) {
            response.setStatus(401);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":\"E2004\",\"message\":\"设备未授权，请先登录\"}");
        }
    }
}
