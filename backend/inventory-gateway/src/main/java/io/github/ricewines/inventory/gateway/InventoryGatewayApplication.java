package io.github.ricewines.inventory.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * API 网关：本地运行统一访问 5100（5100~5199 段；Docker 容器内 8080），按 /api 路由转发到库存服务。
 * 启动类统一使用 Inventory 前缀命名，与其他模块保持一致。
 *
 * @author 池老师
 */
@EnableDiscoveryClient
@SpringBootApplication
public class InventoryGatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryGatewayApplication.class, args);
    }
}
