package com.payflow.common.config;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(classes = {DatabaseConfig.class})
@EnableConfigurationProperties(DataSourceProperties.class)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/payflow_dev",
        "spring.datasource.username=payflow",
        "spring.datasource.password=payflow",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.hikari.maximum-pool-size=20",
        "spring.datasource.hikari.minimum-idle=5",
        "spring.datasource.hikari.max-lifetime=1800000",
        "spring.datasource.hikari.idle-timeout=300000"
})
public class DatabaseConfigTest {

    @Autowired
    private DataSource dataSource;

    @Test
    public void testHikariDataSourceConfiguration() {
        assertNotNull(dataSource);
        assertTrue(dataSource instanceof HikariDataSource);
        
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertEquals(20, hikari.getMaximumPoolSize());
        assertEquals(5, hikari.getMinimumIdle());
        assertEquals(1800000, hikari.getMaxLifetime());
        assertEquals(300000, hikari.getIdleTimeout());
        assertEquals("jdbc:postgresql://localhost:5432/payflow_dev", hikari.getJdbcUrl());
        assertEquals("payflow", hikari.getUsername());
    }
}
