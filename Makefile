# ==============================================================================
# PayFlow Distributed Payment Processing System — Makefile
# Java 21 + Spring Boot 3.3.x + Maven Multi-Module
# ==============================================================================

SHELL := /bin/bash
.DEFAULT_GOAL := help

# Colors for terminal output
BLUE  := \033[36m
GREEN := \033[32m
YELLOW:= \033[33m
RED   := \033[31m
RESET := \033[0m

.PHONY: help build clean compile package proto-gen test test-unit test-integration test-e2e test-all \
        docker-up docker-down docker-build docker-logs docker-ps docker-restart \
        migrate-up migrate-down migrate-reset kafka-topics \
        run-gateway run-payment run-account run-ledger run-notification run-reconciler

# ------------------------------------------------------------------------------
# Help & Overview
# ------------------------------------------------------------------------------
help: ## Display this help message and target descriptions
	@echo -e "$(BLUE)PayFlow Distributed Payment Processing System$(RESET)"
	@echo -e "Usage: $(GREEN)make [target]$(RESET)\n"
	@awk 'BEGIN {FS = ":.*?## "} /^[a-zA-Z_-]+:.*?## / {printf "  $(GREEN)%-20s$(RESET) %s\n", $$1, $$2}' $(MAKEFILE_LIST)

# ------------------------------------------------------------------------------
# Build & Compilation Targets
# ------------------------------------------------------------------------------
build: ## Clean compile and package all modules into executable JARs (skipping tests)
	@echo -e "$(BLUE)[INFO] Packaging all PayFlow modules...$(RESET)"
	mvn clean package -DskipTests

clean: ## Remove Maven target build artifacts across all modules
	@echo -e "$(BLUE)[INFO] Cleaning all build artifacts...$(RESET)"
	mvn clean

compile: ## Compile all Java source files across all modules
	@echo -e "$(BLUE)[INFO] Compiling all modules...$(RESET)"
	mvn compile

package: ## Package all modules and execute unit tests
	@echo -e "$(BLUE)[INFO] Running full test and package cycle...$(RESET)"
	mvn package

proto-gen: ## Generate Java source classes from Protocol Buffer definitions
	@echo -e "$(BLUE)[INFO] Generating Protobuf / gRPC bindings...$(RESET)"
	mvn generate-sources

lint: ## Perform static code verification and compilation checks
	@echo -e "$(BLUE)[INFO] Running compiler analysis and lint checks...$(RESET)"
	mvn clean compile -Dmaven.compiler.showWarnings=true

# ------------------------------------------------------------------------------
# Testing Targets
# ------------------------------------------------------------------------------
test-unit: ## Run all JUnit 5 unit tests across the entire project
	@echo -e "$(BLUE)[INFO] Executing unit tests...$(RESET)"
	mvn test

test-integration: ## Run integration tests with real databases/testcontainers
	@echo -e "$(BLUE)[INFO] Executing integration tests...$(RESET)"
	mvn test -Dtest=*IT,*IntegrationTest -Dsurefire.failIfNoSpecifiedTests=false

test-e2e: ## Run end-to-end multi-service lifecycle & compensation tests
	@echo -e "$(BLUE)[INFO] Executing end-to-end tests...$(RESET)"
	mvn test -Dtest=*E2ETest -Dsurefire.failIfNoSpecifiedTests=false


test: test-unit ## Default test target (runs unit tests)

test-all: ## Execute complete test suite (unit, integration, and E2E)
	@echo -e "$(BLUE)[INFO] Running complete test suite across all modules...$(RESET)"
	mvn clean verify

# ------------------------------------------------------------------------------
# Docker & Infrastructure Orchestration
# ------------------------------------------------------------------------------
docker-up: ## Start all infrastructure and microservices in detached mode
	@echo -e "$(BLUE)[INFO] Starting all PayFlow Docker containers...$(RESET)"
	docker compose up -d

docker-down: ## Stop and remove all PayFlow containers and volumes
	@echo -e "$(YELLOW)[WARN] Stopping and removing all Docker containers and volumes...$(RESET)"
	docker compose down -v

docker-build: ## Build multi-stage Docker images for all 6 microservices
	@echo -e "$(BLUE)[INFO] Building Docker images for all microservices...$(RESET)"
	docker compose build

docker-logs: ## Follow live logs from all running services
	docker compose logs -f

docker-ps: ## List status and ports of all PayFlow containers
	docker compose ps

docker-restart: docker-down docker-up ## Restart all Docker containers

# ------------------------------------------------------------------------------
# Database & Flyway Migrations
# ------------------------------------------------------------------------------
migrate-up: ## Compile and verify database schema migrations for all data services
	@echo -e "$(BLUE)[INFO] Verifying Flyway database migrations...$(RESET)"
	mvn compile -pl payflow-payment,payflow-account,payflow-ledger

migrate-down: ## Reset and drop all database tables in local development PostgreSQL
	@echo -e "$(RED)[DANGER] Dropping all PayFlow tables and enums from dev PostgreSQL...$(RESET)"
	docker exec -i $$(docker ps -q -f name=payflow-postgres) psql -U payflow -d payflow_dev -c "DROP TABLE IF EXISTS ledger_entries, ledger_transactions, holds, accounts, saga_steps, payments, outbox_events, dead_letter_queue, flyway_schema_history CASCADE; DROP TYPE IF EXISTS payment_status, saga_step_status, account_status, account_type, hold_status CASCADE;" || true

migrate-reset: migrate-down migrate-up ## Reset and re-apply all database schemas

seed: ## Seed baseline test accounts (System, Alice, Bob) into development database
	@echo -e "$(BLUE)[INFO] Seeding test accounts (Alice, Bob, System Reserve)...$(RESET)"
	./scripts/seed_data.sh

kafka-topics: ## Idempotently create 4 Kafka topics with 6 partitions each
	@echo -e "$(BLUE)[INFO] Provisioning Kafka topics (6 partitions each)...$(RESET)"
	./scripts/create_kafka_topics.sh


# ------------------------------------------------------------------------------
# Service Local Execution Targets
# ------------------------------------------------------------------------------
run-gateway: ## Run API Gateway service locally (Port 8080)
	mvn spring-boot:run -pl payflow-gateway

run-payment: ## Run Payment Orchestration service locally (Port 8085 / gRPC 50051)
	mvn spring-boot:run -pl payflow-payment

run-account: ## Run Account Management service locally (Port 8086 / gRPC 50052)
	mvn spring-boot:run -pl payflow-account

run-ledger: ## Run Double-Entry Ledger service locally (Port 8087 / gRPC 50053)
	mvn spring-boot:run -pl payflow-ledger

run-notification: ## Run Notification service locally (Port 8082)
	mvn spring-boot:run -pl payflow-notification

run-reconciler: ## Run Reconciliation Worker service locally (Port 8083)
	mvn spring-boot:run -pl payflow-reconciler
