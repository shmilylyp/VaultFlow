package com.vaultflow.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.DataSourceInitializer;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 默认文件型 H2（用户重启后账号与同步配置不丢失），启动时自动建表；
 * Docker/Cloud 通过 APP_DB_URL 注入文件型 H2、MySQL 或 PostgreSQL。
 * 第 15 周：数据源参数从环境变量读取，凭据不入库不入代码。
 */
@Configuration
public class DataSourceConfig {

    @Bean
    public DataSource dataSource(
            @Value("${spring.datasource.url:jdbc:h2:file:${app.data.dir}/notes;MODE=MySQL;DB_CLOSE_DELAY=-1}") String url,
            @Value("${spring.datasource.driver-class-name:org.h2.Driver}") String driver,
            @Value("${spring.datasource.username:sa}") String username,
            @Value("${spring.datasource.password:}") String password) throws Exception {
        ensureH2Directory(url);
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName(driver);
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        return ds;
    }

    /** H2 不会自动创建不存在的父目录，启动时补齐以保证文件型库可用。 */
    private static void ensureH2Directory(String url) throws Exception {
        if (!url.startsWith("jdbc:h2:file:")) return;
        String rest = url.substring("jdbc:h2:file:".length());
        int semicolon = rest.indexOf(';');
        String file = semicolon >= 0 ? rest.substring(0, semicolon) : rest;
        int slash = Math.max(file.lastIndexOf('/'), file.lastIndexOf('\\'));
        if (slash > 0) Files.createDirectories(Path.of(file.substring(0, slash)));
    }

    @Bean
    public DataSourceInitializer dataSourceInitializer(DataSource dataSource) {
        DataSourceInitializer initializer = new DataSourceInitializer();
        initializer.setDataSource(dataSource);
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.addScript(new ClassPathResource("db/schema.sql"));
        initializer.setDatabasePopulator(populator);
        return initializer;
    }
}
