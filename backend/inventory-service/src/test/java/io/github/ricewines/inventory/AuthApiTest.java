package io.github.ricewines.inventory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 认证、注册、可信设备免登录与登出接口集成测试。 */
class AuthApiTest extends ApiTestSupport {

    @Test
    @DisplayName("账号密码登录成功；密码错误返回 401；未登录访问受保护接口返回 401")
    void loginAndUnauthorized() throws Exception {
        MvcResult ok = postJson("/api/auth/login", "{\"username\":\"admin\",\"password\":\"123456\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("0"))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.role").value("admin"))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andReturn();
        String token = read(ok, "$.data.token");

        postJson("/api/auth/login", "{\"username\":\"admin\",\"password\":\"wrong\"}", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E2003"));

        mockMvc.perform(get("/api/auth/me").header("X-Device-Id", "dev-without-login-001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E4010"));

        getJson("/api/auth/me", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"));
    }

    @Test
    @DisplayName("注册：成功返回 member 会话；重复账号 409；密码过短 400")
    void registerRules() throws Exception {
        postJson("/api/auth/register",
                "{\"username\":\"newmember\",\"displayName\":\"新成员\",\"password\":\"pass1234\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("newmember"))
                .andExpect(jsonPath("$.data.role").value("member"))
                .andExpect(jsonPath("$.data.token").isNotEmpty());

        postJson("/api/auth/register",
                "{\"username\":\"newmember\",\"displayName\":\"重复\",\"password\":\"pass1234\"}", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("E2002"));

        postJson("/api/auth/register",
                "{\"username\":\"shortpwd\",\"displayName\":\"短密码\",\"password\":\"123\"}", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));
    }

    @Test
    @DisplayName("可信设备：绑定后携带设备号免登录，取消信任后失效")
    void trustedDeviceFlow() throws Exception {
        String token = adminToken();
        String deviceId = "tablet-kitchen-001";

        postJson("/api/auth/trust-device",
                "{\"deviceId\":\"" + deviceId + "\",\"deviceName\":\"厨房平板\"}", token)
                .andExpect(status().isOk());

        postJson("/api/auth/device-login", "{\"deviceId\":\"" + deviceId + "\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.token").isNotEmpty());

        // 不带 Token，仅凭受信任设备号即可访问受保护接口
        mockMvc.perform(get("/api/items").header("X-Device-Id", deviceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("0"));

        deleteReq("/api/auth/trust-device/" + deviceId, token)
                .andExpect(status().isOk());

        postJson("/api/auth/device-login", "{\"deviceId\":\"" + deviceId + "\"}", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E2004"));

        mockMvc.perform(get("/api/items").header("X-Device-Id", deviceId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("登出后原 Token 立即失效")
    void logoutInvalidatesToken() throws Exception {
        String token = adminToken();
        getJson("/api/auth/me", token).andExpect(status().isOk());

        postJson("/api/auth/logout", "{}", token).andExpect(status().isOk());

        getJson("/api/auth/me", token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E4010"));
    }

    @Test
    @DisplayName("登录时携带 deviceId 会自动将该设备登记为可信设备")
    void loginWithDeviceIdBindsDevice() throws Exception {
        String deviceId = "phone-auto-bind-001";
        MvcResult res = postJson("/api/auth/login",
                "{\"username\":\"admin\",\"password\":\"123456\",\"deviceId\":\"" + deviceId + "\"}", null)
                .andExpect(status().isOk())
                .andReturn();
        assertThat((String) read(res, "$.data.token")).isNotBlank();

        postJson("/api/auth/device-login", "{\"deviceId\":\"" + deviceId + "\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"));
    }
}
