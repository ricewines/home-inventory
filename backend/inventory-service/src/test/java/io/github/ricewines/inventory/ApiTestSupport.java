package io.github.ricewines.inventory;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 接口集成测试基类：真实 Spring 上下文 + Flyway 内存 H2 + 完整安全过滤链，每个测试方法事务回滚。
 * <p>
 * 显式声明 classes = InventoryServiceApplication.class：不依赖“从测试包向上搜索
 * @SpringBootConfiguration”的隐式发现逻辑，避免增量编译产生残缺 target/classes
 * （缺少启动类字节码）时全部集成测试以 initializationError 失败。
 */
@SpringBootTest(classes = InventoryServiceApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class ApiTestSupport {
    protected static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired
    protected MockMvc mockMvc;

    protected ResultActions postJson(String url, String json, String token) throws Exception {
        return mockMvc.perform(withToken(post(url).contentType(JSON).content(json), token));
    }

    protected ResultActions putJson(String url, String json, String token) throws Exception {
        return mockMvc.perform(withToken(put(url).contentType(JSON).content(json), token));
    }

    protected ResultActions patchJson(String url, String json, String token) throws Exception {
        return mockMvc.perform(withToken(patch(url).contentType(JSON).content(json), token));
    }

    protected ResultActions getJson(String url, String token) throws Exception {
        return mockMvc.perform(withToken(get(url), token));
    }

    protected ResultActions deleteReq(String url, String token) throws Exception {
        return mockMvc.perform(withToken(delete(url), token));
    }

    protected MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder, String token) {
        if (token != null && !token.isBlank()) builder.header("X-Auth-Token", token);
        return builder;
    }

    protected String adminToken() throws Exception {
        return loginAs("admin", "123456");
    }

    protected String loginAs(String username, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return read(res, "$.data.token");
    }

    protected String body(MvcResult res) throws Exception {
        return res.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    protected <T> T read(MvcResult res, String path) throws Exception {
        return JsonPath.read(body(res), path);
    }

    protected static String today() {
        return java.time.LocalDate.now().toString();
    }

    protected static String todayPlus(int days) {
        return java.time.LocalDate.now().plusDays(days).toString();
    }
}
