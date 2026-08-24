package com.payflow.common.config;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PayflowPropertiesTest {

    private Validator validator;
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PayflowAutoConfiguration.class));

    @BeforeEach
    void setUp() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Nested
    @DisplayName("Default Properties Tests")
    class DefaultPropertiesTests {

        @Test
        @DisplayName("Default properties are populated correctly and pass validation")
        void shouldHaveValidDefaults() {
            PayflowProperties props = new PayflowProperties();

            // Server defaults
            assertThat(props.getServer().getGrpcPort()).isEqualTo("50051");
            assertThat(props.getServer().getHttpPort()).isEqualTo("8080");

            // Postgres defaults
            assertThat(props.getPostgres().getHost()).isEqualTo("localhost");
            assertThat(props.getPostgres().getPort()).isEqualTo(5432);
            assertThat(props.getPostgres().getUser()).isEqualTo("payflow");
            assertThat(props.getPostgres().getPassword()).isEqualTo("payflow");
            assertThat(props.getPostgres().getDbName()).isEqualTo("payflow_dev");
            assertThat(props.getPostgres().getSslMode()).isEqualTo("disable");
            assertThat(props.getPostgres().dsn())
                    .isEqualTo("jdbc:postgresql://localhost:5432/payflow_dev?sslmode=disable");

            // Redis defaults
            assertThat(props.getRedis().getHost()).isEqualTo("localhost");
            assertThat(props.getRedis().getPort()).isEqualTo(6379);
            assertThat(props.getRedis().getPassword()).isEmpty();
            assertThat(props.getRedis().getDatabase()).isEqualTo(0);

            // Kafka defaults
            assertThat(props.getKafka().getBrokers()).containsExactly("localhost:9092");
            assertThat(props.getKafka().getGroupId()).isEqualTo("payflow");

            // Jaeger defaults
            assertThat(props.getJaeger().getEndpoint()).isEqualTo("localhost:4317");

            // Validation check
            Set<ConstraintViolation<PayflowProperties>> violations = validator.validate(props);
            assertThat(violations).isEmpty();
        }
    }

    @Nested
    @DisplayName("Spring Boot Context Property Binding Tests")
    class PropertyBindingTests {

        @Test
        @DisplayName("Properties can be overridden via Spring Boot environment/configuration")
        void shouldOverridePropertiesFromEnvironment() {
            contextRunner
                    .withPropertyValues(
                            "payflow.server.grpc-port=9999",
                            "payflow.server.http-port=8088",
                            "payflow.postgres.host=db.internal",
                            "payflow.postgres.port=5433",
                            "payflow.postgres.user=produser",
                            "payflow.postgres.password=secret",
                            "payflow.postgres.db-name=payflow_prod",
                            "payflow.postgres.ssl-mode=require",
                            "payflow.redis.host=redis.internal",
                            "payflow.redis.port=6380",
                            "payflow.redis.database=2",
                            "payflow.kafka.brokers=kafka1:9092,kafka2:9092",
                            "payflow.kafka.group-id=custom-group",
                            "payflow.jaeger.endpoint=jaeger.internal:4317"
                    )
                    .run(context -> {
                        assertThat(context).hasSingleBean(PayflowProperties.class);
                        PayflowProperties props = context.getBean(PayflowProperties.class);

                        assertThat(props.getServer().getGrpcPort()).isEqualTo("9999");
                        assertThat(props.getServer().getHttpPort()).isEqualTo("8088");

                        assertThat(props.getPostgres().getHost()).isEqualTo("db.internal");
                        assertThat(props.getPostgres().getPort()).isEqualTo(5433);
                        assertThat(props.getPostgres().getUser()).isEqualTo("produser");
                        assertThat(props.getPostgres().getDbName()).isEqualTo("payflow_prod");
                        assertThat(props.getPostgres().getSslMode()).isEqualTo("require");
                        assertThat(props.getPostgres().dsn())
                                .isEqualTo("jdbc:postgresql://db.internal:5433/payflow_prod?sslmode=require");

                        assertThat(props.getRedis().getHost()).isEqualTo("redis.internal");
                        assertThat(props.getRedis().getPort()).isEqualTo(6380);
                        assertThat(props.getRedis().getDatabase()).isEqualTo(2);

                        assertThat(props.getKafka().getBrokers()).containsExactly("kafka1:9092", "kafka2:9092");
                        assertThat(props.getKafka().getGroupId()).isEqualTo("custom-group");

                        assertThat(props.getJaeger().getEndpoint()).isEqualTo("jaeger.internal:4317");
                    });
        }
    }

    @Nested
    @DisplayName("Validation Constraint Tests")
    class ValidationConstraintTests {

        @Test
        @DisplayName("Validation fails when required fields are blank")
        void shouldFailWhenRequiredFieldsAreBlank() {
            PayflowProperties props = new PayflowProperties();
            props.getPostgres().setHost("");
            props.getPostgres().setUser("   ");
            props.getPostgres().setDbName("");
            props.getServer().setGrpcPort("");
            props.getRedis().setHost("");
            props.getJaeger().setEndpoint("");

            Set<ConstraintViolation<PayflowProperties>> violations = validator.validate(props);
            assertThat(violations).hasSize(6);
        }

        @Test
        @DisplayName("Validation fails when Kafka brokers list is empty")
        void shouldFailWhenKafkaBrokersEmpty() {
            PayflowProperties props = new PayflowProperties();
            props.getKafka().setBrokers(new ArrayList<>());

            Set<ConstraintViolation<PayflowProperties>> violations = validator.validate(props);
            assertThat(violations).hasSize(1);
            assertThat(violations.iterator().next().getPropertyPath().toString()).isEqualTo("kafka.brokers");
        }

        @Test
        @DisplayName("Validation fails when port numbers are out of range")
        void shouldFailWhenPortOutOfRange() {
            PayflowProperties props = new PayflowProperties();
            props.getPostgres().setPort(0);
            props.getRedis().setPort(70000);
            props.getRedis().setDatabase(-1);

            Set<ConstraintViolation<PayflowProperties>> violations = validator.validate(props);
            assertThat(violations).hasSize(3);
        }
    }
}
