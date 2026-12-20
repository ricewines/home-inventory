package io.github.ricewines.inventory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * H2 控制台回归测试（真实 HTTP，经 Tomcat 与完整安全过滤链）。
 * <p>
 * 背景：Spring Boot 4 模块化后，H2 Console 的自动配置从 spring-boot-autoconfigure
 * 拆分到独立模块 spring-boot-h2console。缺少该依赖时，即便配置了
 * spring.h2.console.enabled=true，H2 Console 的 Servlet 也不会被注册，
 * 访问 /h2-console 会落入静态资源处理器并报：
 * NoResourceFoundException: No static resource h2-console for request '/h2-console'（500）。
 */
@SpringBootTest(classes = InventoryServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class H2ConsoleAccessTest {

    @Value("${local.server.port:0}")
    private int port;

    @Test
    @DisplayName("H2 控制台：匿名访问 /h2-console/login.jsp 返回登录页（回归 No static resource 报错）")
    void h2ConsoleLoginPageAccessibleAnonymously() throws Exception {
        // 不携带任何 Token，验证 /h2-console/** 在安全配置中已放行
        HttpResponse<String> resp = sendGet("/h2-console/login.jsp");
        assertThat(resp.statusCode()).isEqualTo(200);
        // H2 登录页包含登录表单关键字，确认由 H2 Console Servlet 而非静态资源处理器响应
        assertThat(resp.body()).containsIgnoringCase("login");
    }

    @Test
    @DisplayName("H2 控制台：访问 /h2-console/ 不再落到静态资源处理器")
    void h2ConsoleRootReachable() throws Exception {
        HttpResponse<String> resp = sendGet("/h2-console/");
        // H2 Console 根路径正常返回 200（frame 页面）
        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(resp.body()).doesNotContain("No static resource");
    }

    /** 发送 GET 请求（自动跟随重定向）。 */
    private HttpResponse<String> sendGet(String path) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
