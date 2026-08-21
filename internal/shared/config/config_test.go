package config

import (
	"testing"
)

func TestDefaultConfig(t *testing.T) {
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

	if err := cfg.Validate(); err != nil {
		t.Errorf("expected default config to pass validation, got: %v", err)
	}
}

func TestEnvOverride(t *testing.T) {
	t.Setenv("PAYFLOW_GRPC_PORT", "9999")
	t.Setenv("PAYFLOW_POSTGRES_DB", "payflow_prod")
	t.Setenv("PAYFLOW_KAFKA_BROKERS", "kafka1:9092, kafka2:9092")
	t.Setenv("PAYFLOW_REDIS_DB", "2")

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
	if err := cfg.Validate(); err != nil {
		t.Errorf("expected overridden config to pass validation, got: %v", err)
	}
}

func TestEmptyPrefixAndFallback(t *testing.T) {
	t.Setenv("PAYFLOW_GRPC_PORT", "7777")

	cfg := Load("")
	if cfg.Server.GRPCPort != "7777" {
		t.Errorf("expected GRPCPort 7777 from PAYFLOW_ fallback, got %s", cfg.Server.GRPCPort)
	}

	t.Setenv("GRPC_PORT", "8888")
	cfgDirect := Load("CUSTOM")
	if cfgDirect.Server.GRPCPort != "8888" {
		t.Errorf("expected GRPCPort 8888 from direct key, got %s", cfgDirect.Server.GRPCPort)
	}
}

func TestEdgeCases(t *testing.T) {
	// Invalid Redis DB integer string
	t.Setenv("PAYFLOW_REDIS_DB", "invalid_number")

	// Empty/spaces Kafka brokers
	t.Setenv("PAYFLOW_KAFKA_BROKERS", " , , ")

	cfg := Load("PAYFLOW")

	if cfg.Redis.DB != 0 {
		t.Errorf("expected fallback Redis DB 0 on invalid parse, got %d", cfg.Redis.DB)
	}
	if len(cfg.Kafka.Brokers) != 1 || cfg.Kafka.Brokers[0] != "localhost:9092" {
		t.Errorf("expected fallback Kafka Brokers [localhost:9092], got %v", cfg.Kafka.Brokers)
	}
}

func TestValidateErrors(t *testing.T) {
	var nilConfig *Config
	if err := nilConfig.Validate(); err == nil {
		t.Error("expected error on nil config validate")
	}

	cfg := Load("PAYFLOW")
	cfg.Postgres.Host = ""
	if err := cfg.Validate(); err == nil {
		t.Error("expected error when Postgres.Host is empty")
	}

	cfg = Load("PAYFLOW")
	cfg.Kafka.Brokers = []string{}
	if err := cfg.Validate(); err == nil {
		t.Error("expected error when Kafka.Brokers is empty")
	}
}
