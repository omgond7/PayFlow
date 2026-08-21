package config

import (
	"os"
	"testing"
)

func TestDefaultConfig(t *testing.T) {
	// Clear any relevant env vars
	envVars := []string{
		"PAYFLOW_GRPC_PORT", "PAYFLOW_HTTP_PORT",
		"PAYFLOW_POSTGRES_HOST", "PAYFLOW_POSTGRES_PORT", "PAYFLOW_POSTGRES_USER",
		"PAYFLOW_POSTGRES_PASSWORD", "PAYFLOW_POSTGRES_DB", "PAYFLOW_POSTGRES_SSLMODE",
		"PAYFLOW_REDIS_ADDR", "PAYFLOW_REDIS_PASSWORD", "PAYFLOW_REDIS_DB",
		"PAYFLOW_KAFKA_BROKERS", "PAYFLOW_KAFKA_GROUP_ID",
		"PAYFLOW_JAEGER_ENDPOINT",
		"GRPC_PORT", "HTTP_PORT",
	}
	for _, env := range envVars {
		os.Unsetenv(env)
	}

	cfg := Load("PAYFLOW")

	// Verify defaults
	if cfg.Server.GRPCPort != "50051" {
		t.Errorf("expected default GRPCPort 50051, got %s", cfg.Server.GRPCPort)
	}
	if cfg.Server.HTTPPort != "8080" {
		t.Errorf("expected default HTTPPort 8080, got %s", cfg.Server.HTTPPort)
	}

	expectedDSN := "postgres://payflow:payflow@localhost:5432/payflow_dev?sslmode=disable"
	if cfg.Postgres.DSN() != expectedDSN {
		t.Errorf("expected DSN %s, got %s", expectedDSN, cfg.Postgres.DSN())
	}

	if cfg.Redis.Addr != "localhost:6379" {
		t.Errorf("expected default Redis Addr localhost:6379, got %s", cfg.Redis.Addr)
	}
	if cfg.Redis.DB != 0 {
		t.Errorf("expected default Redis DB 0, got %d", cfg.Redis.DB)
	}

	if len(cfg.Kafka.Brokers) != 1 || cfg.Kafka.Brokers[0] != "localhost:9092" {
		t.Errorf("expected default Kafka Brokers [localhost:9092], got %v", cfg.Kafka.Brokers)
	}
	if cfg.Kafka.GroupID != "payflow" {
		t.Errorf("expected default Kafka GroupID payflow, got %s", cfg.Kafka.GroupID)
	}

	if cfg.Jaeger.Endpoint != "localhost:4317" {
		t.Errorf("expected default Jaeger Endpoint localhost:4317, got %s", cfg.Jaeger.Endpoint)
	}
}

func TestEnvOverride(t *testing.T) {
	os.Setenv("PAYFLOW_GRPC_PORT", "9999")
	defer os.Unsetenv("PAYFLOW_GRPC_PORT")

	os.Setenv("PAYFLOW_POSTGRES_DB", "payflow_prod")
	defer os.Unsetenv("PAYFLOW_POSTGRES_DB")

	os.Setenv("PAYFLOW_KAFKA_BROKERS", "kafka1:9092, kafka2:9092")
	defer os.Unsetenv("PAYFLOW_KAFKA_BROKERS")

	os.Setenv("PAYFLOW_REDIS_DB", "2")
	defer os.Unsetenv("PAYFLOW_REDIS_DB")

	cfg := Load("PAYFLOW")

	if cfg.Server.GRPCPort != "9999" {
		t.Errorf("expected GRPCPort 9999, got %s", cfg.Server.GRPCPort)
	}
	if cfg.Postgres.DBName != "payflow_prod" {
		t.Errorf("expected DBName payflow_prod, got %s", cfg.Postgres.DBName)
	}
	if len(cfg.Kafka.Brokers) != 2 || cfg.Kafka.Brokers[0] != "kafka1:9092" || cfg.Kafka.Brokers[1] != "kafka2:9092" {
		t.Errorf("expected Brokers [kafka1:9092 kafka2:9092], got %v", cfg.Kafka.Brokers)
	}
	if cfg.Redis.DB != 2 {
		t.Errorf("expected Redis DB 2, got %d", cfg.Redis.DB)
	}
}

func TestEmptyPrefixAndFallback(t *testing.T) {
	os.Setenv("GRPC_PORT", "7777")
	defer os.Unsetenv("GRPC_PORT")

	cfg := Load("")
	if cfg.Server.GRPCPort != "7777" {
		t.Errorf("expected GRPCPort 7777 from direct key, got %s", cfg.Server.GRPCPort)
	}
}

func TestEdgeCases(t *testing.T) {
	// Invalid Redis DB integer string
	os.Setenv("PAYFLOW_REDIS_DB", "invalid_number")
	defer os.Unsetenv("PAYFLOW_REDIS_DB")

	// Empty/spaces Kafka brokers
	os.Setenv("PAYFLOW_KAFKA_BROKERS", " , , ")
	defer os.Unsetenv("PAYFLOW_KAFKA_BROKERS")

	cfg := Load("PAYFLOW")

	if cfg.Redis.DB != 0 {
		t.Errorf("expected fallback Redis DB 0 on invalid parse, got %d", cfg.Redis.DB)
	}
	if len(cfg.Kafka.Brokers) != 1 || cfg.Kafka.Brokers[0] != "localhost:9092" {
		t.Errorf("expected fallback Kafka Brokers [localhost:9092], got %v", cfg.Kafka.Brokers)
	}
}
