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
                            "payflow.jaeger.endpoint=jaeger.internal:4317")
                    .run(context -> {
                        assertThat(context).hasSingleBean(PayflowProperties.class);
                        PayflowProperties props = context.getBean(PayflowProperties.class);

                        assertThat(props.getServer().getGrpcPort()).isEqualTo("9999");
                        assertThat(props.getServer().getHttpPort()).isEqualTo("8088");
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
            props.getServer().setGrpcPort("");
            props.getServer().setHttpPort("   ");
            props.getJaeger().setEndpoint("");

            Set<ConstraintViolation<PayflowProperties>> violations = validator.validate(props);
            assertThat(violations).hasSize(3);
        }
    }
}
