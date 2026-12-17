package io.github.ricewines.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 家庭全屋库存管理系统 - 核心业务服务。
 *
 * <p>技术栈：Spring Cloud + H2 + Flyway + jOOQ。
 * 所有计算口径以 docs/PRD.md 第 7 节为准，SQL 实现见 db/migration/V1__schema.sql。</p>
 */
@EnableDiscoveryClient
@EnableFeignClients
@EnableScheduling
@SpringBootApplication(scanBasePackages = "io.github.ricewines.inventory")
public class InventoryServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
