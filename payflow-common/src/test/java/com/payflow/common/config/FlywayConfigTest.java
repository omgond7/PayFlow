package com.payflow.common.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.flyway.FlywayProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

public class FlywayConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withPropertyValues(
                    "spring.flyway.enabled=true",
                    "spring.flyway.locations=classpath:db/migration",
                    "spring.flyway.baseline-on-migrate=true"
            )
            .withUserConfiguration(TestConfig.class);

    @EnableConfigurationProperties(FlywayProperties.class)
    static class TestConfig {
    }

    @Test
    void testFlywayPropertiesConfiguration() {
        contextRunner.run(context -> {
            FlywayProperties properties = context.getBean(FlywayProperties.class);
            assertNotNull(properties);
            assertTrue(properties.isEnabled());
            assertEquals(List.of("classpath:db/migration"), properties.getLocations());
            assertTrue(properties.isBaselineOnMigrate());
        });
    }

    @Test
    void testFlywayConfigurationBuilderWithMockDataSource() {
        DataSource mockDataSource = mock(DataSource.class);
        Flyway flyway = Flyway.configure()
                .dataSource(mockDataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .load();

        assertNotNull(flyway);
        assertNotNull(flyway.getConfiguration());
        assertEquals("classpath:db/migration", flyway.getConfiguration().getLocations()[0].getDescriptor());
        assertTrue(flyway.getConfiguration().isBaselineOnMigrate());
    }
}
