package com.payflow.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * Central configuration properties for PayFlow services.
 * Loaded from application.yml or environment variables prefixed with "payflow" (e.g. PAYFLOW_POSTGRES_HOST).
 */
@ConfigurationProperties(prefix = "payflow")
@Validated
public class PayflowProperties {

    @Valid
    @NotNull
    private ServerProperties server = new ServerProperties();

    @Valid
    @NotNull
    private PostgresProperties postgres = new PostgresProperties();

    @Valid
    @NotNull
    private RedisProperties redis = new RedisProperties();

    @Valid
    @NotNull
    private KafkaProperties kafka = new KafkaProperties();

    @Valid
    @NotNull
    private JaegerProperties jaeger = new JaegerProperties();

    public ServerProperties getServer() {
        return server;
    }

    public void setServer(ServerProperties server) {
        this.server = server;
    }

    public PostgresProperties getPostgres() {
        return postgres;
    }

    public void setPostgres(PostgresProperties postgres) {
        this.postgres = postgres;
    }

    public RedisProperties getRedis() {
        return redis;
    }

    public void setRedis(RedisProperties redis) {
        this.redis = redis;
    }

    public KafkaProperties getKafka() {
        return kafka;
    }

    public void setKafka(KafkaProperties kafka) {
        this.kafka = kafka;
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

    public static class PostgresProperties {
        @NotBlank(message = "postgres.host is required")
        private String host = "localhost";

        @Min(value = 1, message = "postgres.port must be >= 1")
        @Max(value = 65535, message = "postgres.port must be <= 65535")
        private int port = 5432;

        @NotBlank(message = "postgres.user is required")
        private String user = "payflow";

        private String password = "payflow";

        @NotBlank(message = "postgres.db-name is required")
        private String dbName = "payflow_dev";

        private String sslMode = "disable";

        /**
         * Returns standard PostgreSQL JDBC connection URL.
         */
        public String dsn() {
            return String.format("jdbc:postgresql://%s:%d/%s?sslmode=%s", host, port, dbName, sslMode);
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public String getUser() {
            return user;
        }

        public void setUser(String user) {
            this.user = user;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getDbName() {
            return dbName;
        }

        public void setDbName(String dbName) {
            this.dbName = dbName;
        }

        public String getSslMode() {
            return sslMode;
        }

        public void setSslMode(String sslMode) {
            this.sslMode = sslMode;
        }
    }

    public static class RedisProperties {
        @NotBlank(message = "redis.host is required")
        private String host = "localhost";

        @Min(value = 1, message = "redis.port must be >= 1")
        @Max(value = 65535, message = "redis.port must be <= 65535")
        private int port = 6379;

        private String password = "";

        @Min(value = 0, message = "redis.database must be >= 0")
        private int database = 0;

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public int getDatabase() {
            return database;
        }

        public void setDatabase(int database) {
            this.database = database;
        }
    }

    public static class KafkaProperties {
        @NotEmpty(message = "kafka.brokers must not be empty")
        private List<String> brokers = new ArrayList<>(List.of("localhost:9092"));

        @NotBlank(message = "kafka.group-id is required")
        private String groupId = "payflow";

        public List<String> getBrokers() {
            return brokers;
        }

        public void setBrokers(List<String> brokers) {
            this.brokers = brokers != null ? new ArrayList<>(brokers) : new ArrayList<>();
        }

        public String getGroupId() {
            return groupId;
        }

        public void setGroupId(String groupId) {
            this.groupId = groupId;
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
