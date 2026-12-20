package io.github.ricewines.inventory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 端口配置契约测试：锁定本地运行端口落在 5100~5199 段，
 * 同时 Docker profile 仍覆盖为容器内端口（避免破坏 compose 映射与 nginx upstream）。
 */
class LocalPortConfigTest {

    /**
     * 读取 application.yml 文本并按 YAML 多文档分隔符切分。
     */
    private String[] loadDocuments() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/application.yml")) {
            assertThat(in).as("classpath:/application.yml 应存在").isNotNull();
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return text.split("(?m)^---\\s*$");
        }
    }

    /**
     * 从单个 YAML 文档中提取顶层 server.port 数值（跳过注释与空行）。
     */
    private int serverPortOf(String document) {
        String[] lines = document.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].trim().equals("server:")) continue;
            // server: 块内向下找第一条 port 配置
            for (int j = i + 1; j < lines.length; j++) {
                String line = lines[j].trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("port:")) {
                    return Integer.parseInt(line.substring("port:".length()).trim());
                }
                // 遇到非缩进的同级 key 说明 server 块结束
                if (!lines[j].startsWith(" ")) break;
            }
        }
        throw new AssertionError("未找到 server.port 配置");
    }

    @Test
    @DisplayName("本地默认端口 5101 位于 5100~5199，且 Eureka 默认指向 localhost:5102")
    void localDefaultPortInRange() throws Exception {
        String[] docs = loadDocuments();
        int localPort = serverPortOf(docs[0]);
        assertThat(localPort).isBetween(5100, 5199);
        assertThat(localPort).isEqualTo(5101);
        assertThat(docs[0]).contains("http://localhost:5102/eureka/");
    }

    @Test
    @DisplayName("Docker profile 仍将容器内端口覆盖为 9091")
    void dockerProfileKeepsContainerPort() throws Exception {
        String dockerDoc = java.util.Arrays.stream(loadDocuments())
                .filter(d -> d.contains("on-profile: chixuehuidocker"))
                .findFirst()
                .orElseThrow();
        assertThat(serverPortOf(dockerDoc)).isEqualTo(9091);
    }
}
