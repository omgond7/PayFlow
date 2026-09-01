package com.payflow.common.observability;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Task 48: Custom HealthIndicator validating PostgreSQL database connectivity and pool health.
 * Returns UP when query succeeds, DOWN when database is unreachable.
 */
@Component("postgresDatabase")
@ConditionalOnClass({HealthIndicator.class, DataSource.class})
@ConditionalOnBean(DataSource.class)
public class DatabaseHealthIndicator implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(DatabaseHealthIndicator.class);
    private static final String VALIDATION_QUERY = "SELECT 1";
    private static final int QUERY_TIMEOUT_SECONDS = 3;

    private final DataSource dataSource;

    @Autowired
    public DatabaseHealthIndicator(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Health health() {
        if (dataSource == null) {
            return Health.down().withDetail("database", "PostgreSQL").withDetail("error", "DataSource bean is null").build();
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setNetworkTimeout(null, QUERY_TIMEOUT_SECONDS * 1000);
            try (Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                try (ResultSet resultSet = statement.executeQuery(VALIDATION_QUERY)) {
                    if (resultSet.next()) {
                        Health.Builder builder = Health.up()
                                .withDetail("database", "PostgreSQL")
                                .withDetail("validationQuery", VALIDATION_QUERY)
                                .withDetail("status", "AVAILABLE");

                        addPoolStats(builder);
                        return builder.build();
                    } else {
                        return Health.down()
                                .withDetail("database", "PostgreSQL")
                                .withDetail("error", "Validation query returned no results")
                                .build();
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Database health check failed: {}", e.getMessage());
            return Health.down()
                    .withDetail("database", "PostgreSQL")
                    .withDetail("error", e.getClass().getSimpleName() + ": " + e.getMessage())
                    .withException(e)
                    .build();
        }
    }

    private void addPoolStats(Health.Builder builder) {
        if (dataSource instanceof HikariDataSource hikariDs) {
            HikariPoolMXBean poolMxBean = hikariDs.getHikariPoolMXBean();
            if (poolMxBean != null) {
                builder.withDetail("activeConnections", poolMxBean.getActiveConnections())
                       .withDetail("idleConnections", poolMxBean.getIdleConnections())
                       .withDetail("totalConnections", poolMxBean.getTotalConnections())
                       .withDetail("threadsAwaitingConnection", poolMxBean.getThreadsAwaitingConnection());
            }
        }
    }
}
