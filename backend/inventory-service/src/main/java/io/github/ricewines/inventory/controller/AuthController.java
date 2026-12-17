package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.service.AuthService;
import io.github.ricewines.inventory.service.OperationService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账号相关接口：
 * /api/auth/login 账号密码登录
 * /api/auth/register 注册
 * /api/auth/device-login 可信设备免登录
 * /api/auth/me 当前会话
 * /api/auth/trust-device 绑定当前设备
 */
@RestController
@RequestMapping("/api")
public class AuthController {
    private final AuthService authService;
    private final OperationService operationService;

    public AuthController(AuthService authService, OperationService operationService) {
        this.authService = authService;
        this.operationService = operationService;
    }

    @PostMapping("/auth/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody Dtos.LoginInput in) {
        return ApiResponse.ok(authService.login(in));
    }

    @PostMapping("/auth/register")
    public ApiResponse<Map<String, Object>> register(@RequestBody Dtos.RegisterInput in) {
        return ApiResponse.ok(authService.register(in));
    }

    @PostMapping("/auth/device-login")
    public ApiResponse<Map<String, Object>> deviceLogin(@RequestBody Dtos.DeviceLoginInput in) {
        return ApiResponse.ok(authService.deviceLogin(in));
    }

    @GetMapping("/auth/me")
    public ApiResponse<Map<String, Object>> me() {
        String username = currentUsername();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", username);
        return ApiResponse.ok(out);
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        authService.logout(token);
        return ApiResponse.ok(null);
    }

    @PostMapping("/auth/trust-device")
    public ApiResponse<Void> trustDevice(@RequestBody Dtos.TrustDeviceInput in) {
        authService.trustDevice(currentUsername(), in);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/auth/trust-device/{deviceId}")
    public ApiResponse<Void> untrustDevice(@PathVariable String deviceId) {
        authService.untrustDevice(deviceId);
        return ApiResponse.ok(null);
    }

    // ==================== 反馈 ====================

    @PostMapping("/feedback")
    public ApiResponse<Map<String, Object>> addFeedback(@RequestBody Dtos.FeedbackInput in) {
        String username = nullableUsername();
        return ApiResponse.ok(operationService.addFeedback(username, in));
    }

    @GetMapping("/feedback")
    public ApiResponse<List<Map<String, Object>>> feedbackList() {
        return ApiResponse.ok(operationService.feedbackList());
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            throw io.github.ricewines.inventory.common.AppError.of("E4010", "未登录");
        }
        return auth.getName();
    }

    private String nullableUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return null;
        }
        return auth.getName();
    }
}
