package config

import (
	"fmt"
	"os"
	"strconv"
	"strings"
)

// ServerConfig holds HTTP and gRPC server settings.
type ServerConfig struct {
	GRPCPort string
	HTTPPort string
}

// PostgresConfig holds PostgreSQL connection parameters.
type PostgresConfig struct {
	Host     string
	Port     string
	User     string
	Password string
	DBName   string
	SSLMode  string
}

// DSN formats the PostgreSQL connection string.
func (p PostgresConfig) DSN() string {
	return fmt.Sprintf("postgres://%s:%s@%s:%s/%s?sslmode=%s",
		p.User, p.Password, p.Host, p.Port, p.DBName, p.SSLMode)
}

// RedisConfig holds Redis connection settings.
type RedisConfig struct {
	Addr     string
	Password string
	DB       int
}

// KafkaConfig holds Kafka broker addresses and consumer group ID.
type KafkaConfig struct {
	Brokers []string
	GroupID string
}

// JaegerConfig holds the OTLP/Jaeger exporter endpoint.
type JaegerConfig struct {
	Endpoint string
}

// Config aggregates all subsystem configurations.
type Config struct {
	Server   ServerConfig
	Postgres PostgresConfig
	Redis    RedisConfig
	Kafka    KafkaConfig
	Jaeger   JaegerConfig
}

// envOrDefault looks up an environment variable with a prefix fallback hierarchy.
func envOrDefault(prefix, key, fallback string) string {
	if prefix != "" {
		p := prefix
		if !strings.HasSuffix(p, "_") {
			p = p + "_"
		}
		if val := os.Getenv(p + key); val != "" {
			return val
		}
		if val := os.Getenv(key); val != "" {
			return val
		}
		return fallback
	}

	if val := os.Getenv("PAYFLOW_" + key); val != "" {
		return val
	}
	if val := os.Getenv(key); val != "" {
		return val
	}
	return fallback
}

// Load reads configuration from environment variables with sensible defaults.
func Load(prefix string) *Config {
	// Server
	grpcPort := envOrDefault(prefix, "GRPC_PORT", "50051")
	httpPort := envOrDefault(prefix, "HTTP_PORT", "8080")

	// Postgres
	pgHost := envOrDefault(prefix, "POSTGRES_HOST", "localhost")
	pgPort := envOrDefault(prefix, "POSTGRES_PORT", "5432")
	pgUser := envOrDefault(prefix, "POSTGRES_USER", "payflow")
	pgPass := envOrDefault(prefix, "POSTGRES_PASSWORD", "payflow")
	pgDB := envOrDefault(prefix, "POSTGRES_DB", "payflow_dev")
	pgSSL := envOrDefault(prefix, "POSTGRES_SSLMODE", "disable")

	// Redis
	redisAddr := envOrDefault(prefix, "REDIS_ADDR", "localhost:6379")
	redisPass := envOrDefault(prefix, "REDIS_PASSWORD", "")
	redisDBStr := envOrDefault(prefix, "REDIS_DB", "0")
	redisDB, err := strconv.Atoi(redisDBStr)
	if err != nil {
		redisDB = 0
	}

	// Kafka
	kafkaBrokersStr := envOrDefault(prefix, "KAFKA_BROKERS", "localhost:9092")
	var kafkaBrokers []string
	for _, b := range strings.Split(kafkaBrokersStr, ",") {
		trimmed := strings.TrimSpace(b)
		if trimmed != "" {
			kafkaBrokers = append(kafkaBrokers, trimmed)
		}
	}
	if len(kafkaBrokers) == 0 {
		kafkaBrokers = []string{"localhost:9092"}
	}
	kafkaGroupID := envOrDefault(prefix, "KAFKA_GROUP_ID", "payflow")

	// Jaeger
	jaegerEndpoint := envOrDefault(prefix, "JAEGER_ENDPOINT", "localhost:4317")

	return &Config{
		Server: ServerConfig{
			GRPCPort: grpcPort,
			HTTPPort: httpPort,
		},
		Postgres: PostgresConfig{
			Host:     pgHost,
			Port:     pgPort,
			User:     pgUser,
			Password: pgPass,
			DBName:   pgDB,
			SSLMode:  pgSSL,
		},
		Redis: RedisConfig{
			Addr:     redisAddr,
			Password: redisPass,
			DB:       redisDB,
		},
		Kafka: KafkaConfig{
			Brokers: kafkaBrokers,
			GroupID: kafkaGroupID,
		},
		Jaeger: JaegerConfig{
			Endpoint: jaegerEndpoint,
		},
	}
}
