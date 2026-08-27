package com.payflow.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Central custom domain/platform configuration properties for PayFlow services.
 * Infrastructure settings (PostgreSQL, Redis, Kafka) are managed via standard Spring Boot properties (spring.*).
 */
@ConfigurationProperties(prefix = "payflow")
@Validated
public class PayflowProperties {

    @Valid
    @NotNull
    private ServerProperties server = new ServerProperties();

    @Valid
    @NotNull
    private JaegerProperties jaeger = new JaegerProperties();

    public ServerProperties getServer() {
        return server;
    }

    public void setServer(ServerProperties server) {
        this.server = server;
    }

    public JaegerProperties getJaeger() {
        return jaeger;
    }

    public void setJaeger(JaegerProperties jaeger) {
        this.jaeger = jaeger;
    }

    public static class ServerProperties {
        @NotBlank(message = "server.grpc-port is required")
        private String grpcPort = "50051";

        @NotBlank(message = "server.http-port is required")
        private String httpPort = "8080";

        public String getGrpcPort() {
            return grpcPort;
        }

        public void setGrpcPort(String grpcPort) {
            this.grpcPort = grpcPort;
        }

        public String getHttpPort() {
            return httpPort;
        }

        public void setHttpPort(String httpPort) {
            this.httpPort = httpPort;
        }
    }

    public static class JaegerProperties {
        @NotBlank(message = "jaeger.endpoint is required")
        private String endpoint = "localhost:4317";

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }
    }
}

