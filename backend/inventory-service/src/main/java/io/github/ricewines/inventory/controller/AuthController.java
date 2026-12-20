package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.service.AuthService;
import io.github.ricewines.inventory.service.OperationService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 账号相关接口：
 * /api/auth/login 账号密码登录
 * /api/auth/register 注册
 * /api/auth/device-login 可信设备免登录
 * /api/auth/me 当前会话
 * /api/auth/trust-device 绑定当前设备
 *
 * @author 池老师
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

    /** 账号密码登录。 */
    @PostMapping("/auth/login")
    public ApiResponse<Views.SessionView> login(@RequestBody Dtos.LoginInput in) {
        return ApiResponse.ok(authService.login(in));
    }

    /** 注册。 */
    @PostMapping("/auth/register")
    public ApiResponse<Views.SessionView> register(@RequestBody Dtos.RegisterInput in) {
        return ApiResponse.ok(authService.register(in));
    }

    /** 可信设备免登录。 */
    @PostMapping("/auth/device-login")
    public ApiResponse<Views.SessionView> deviceLogin(@RequestBody Dtos.DeviceLoginInput in) {
        return ApiResponse.ok(authService.deviceLogin(in));
    }

    /** 当前会话用户名。 */
    @GetMapping("/auth/me")
    public ApiResponse<Views.MeView> me() {
        return ApiResponse.ok(new Views.MeView(currentUsername()));
    }

    /** 登出。 */
    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        authService.logout(token);
        return ApiResponse.ok(null);
    }

    /** 绑定当前设备为可信设备。 */
    @PostMapping("/auth/trust-device")
    public ApiResponse<Void> trustDevice(@RequestBody Dtos.TrustDeviceInput in) {
        authService.trustDevice(currentUsername(), in);
        return ApiResponse.ok(null);
    }

    /** 取消可信设备。 */
    @DeleteMapping("/auth/trust-device/{deviceId}")
    public ApiResponse<Void> untrustDevice(@PathVariable String deviceId) {
        authService.untrustDevice(deviceId);
        return ApiResponse.ok(null);
    }

    // ==================== 反馈 ====================

    /** 提交反馈（匿名可用）。 */
    @PostMapping("/feedback")
    public ApiResponse<Views.FeedbackCreateView> addFeedback(@RequestBody Dtos.FeedbackInput in) {
        return ApiResponse.ok(operationService.addFeedback(nullableUsername(), in));
    }

    /** 反馈列表（需登录）。 */
    @GetMapping("/feedback")
    public ApiResponse<List<Views.FeedbackView>> feedbackList() {
        return ApiResponse.ok(operationService.feedbackList());
    }

    /** 取当前登录用户名（未登录抛 401）。 */
    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            throw io.github.ricewines.inventory.common.AppError.of("E4010", "未登录");
        }
        return auth.getName();
    }

    /** 取当前用户名（未登录返回 null，供匿名反馈）。 */
    private String nullableUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return null;
        }
        return auth.getName();
    }
}
