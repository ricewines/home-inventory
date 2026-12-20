package io.github.ricewines.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 家庭全屋库存管理系统 - 核心业务服务。
 *
 * <p>技术栈：Spring Cloud + H2 + Flyway + jOOQ。</p>
 * <p>通知方案：后端每日巡检把待办写入 reminder 表，前端轮询 /api/reminders
 * 并通过浏览器 Notification API 弹出桌面通知（免打扰时段只进看板不弹窗），
 * 不引入 OpenFeign 等服务间远程调用组件。</p>
 * <p>所有计算口径以 docs/PRD.md 第 7 节为准，SQL 实现见 db/migration/V1__schema.sql。</p>
 */
@EnableDiscoveryClient
@EnableScheduling
@SpringBootApplication(scanBasePackages = "io.github.ricewines.inventory")
public class InventoryServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
