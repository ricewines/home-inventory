package io.github.ricewines.inventory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.annotation.AnnotatedElementUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 启动类契约测试：保证测试上下文始终能定位到唯一的 @SpringBootConfiguration。
 * <p>
 * 背景：曾出现 7 个 @SpringBootTest 集成测试全部 initializationError，
 * 报 “Unable to find a @SpringBootConfiguration by searching packages upwards from the test”，
 * 原因是增量编译后 target/classes 残缺（缺少启动类字节码）。集成测试现已显式指定
 * classes = InventoryServiceApplication.class，本测试额外锁定启动类注解与包路径不被误改。
 */
class BootConfigurationTest {

    @Test
    @DisplayName("启动类位于 io.github.ricewines.inventory 包且带有 @SpringBootApplication 注解")
    void bootApplicationIsDiscoverable() throws Exception {
        // 通过类加载确认启动类字节码真实存在于主代码输出目录（test classpath）
        Class<?> bootClass = Class.forName("io.github.ricewines.inventory.InventoryServiceApplication");
        // 包路径必须与全部测试类一致，否则按包向上搜索仍会失败
        assertThat(bootClass.getPackageName()).isEqualTo("io.github.ricewines.inventory");
        // @SpringBootApplication 是 @SpringBootConfiguration 的派生注解，必须可被合并注解工具识别
        assertThat(AnnotatedElementUtils.hasAnnotation(bootClass, SpringBootApplication.class)).isTrue();
    }
}
