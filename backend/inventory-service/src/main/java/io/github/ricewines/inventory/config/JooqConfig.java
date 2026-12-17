package io.github.ricewines.inventory.config;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;

import javax.sql.DataSource;

/**
 * jOOQ 配置：使用事务感知的 DataSource 构造 DSLContext。
 *
 * <p>{@link TransactionAwareDataSourceProxy} 保证 jOOQ 每次取连接都经由 Spring 事务同步：
 * 在 {@code @Transactional} 方法内复用同一连接，业务写入、流水追加、历史版本写入
 * 才能处于同一事务并随异常一起回滚；无事务时退化为每次查询独立连接。</p>
 */
@Configuration
public class JooqConfig {

    @Bean
    public DSLContext dslContext(DataSource dataSource) {
        DataSource txAware = new TransactionAwareDataSourceProxy(dataSource);
        return DSL.using(txAware, SQLDialect.H2);
    }
}
