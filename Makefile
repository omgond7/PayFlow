.PHONY: all build clean test-unit test-integration test-e2e test lint proto-gen docker-up docker-down migrate-up migrate-down run-gateway run-payment run-account run-ledger run-notification run-reconciler

all: build

build:
	mvn clean package -DskipTests

clean:
	mvn clean

test-unit:
	mvn test

test-integration:
	mvn verify -P integration-test

test-e2e:
	mvn verify -P e2e-test

test: test-unit

lint:
	mvn compile

proto-gen:
	mvn generate-sources

docker-up:
	docker compose -f deployments/docker-compose.yml up -d

docker-down:
	docker compose -f deployments/docker-compose.yml down -v

migrate-up:
	@echo "Database migrations run automatically on service startup via Flyway"

migrate-down:
	@echo "Database reset handled via docker-down"

run-gateway:
	mvn spring-boot:run -pl payflow-gateway

run-payment:
	mvn spring-boot:run -pl payflow-payment

run-account:
	mvn spring-boot:run -pl payflow-account

run-ledger:
	mvn spring-boot:run -pl payflow-ledger

run-notification:
	mvn spring-boot:run -pl payflow-notification

run-reconciler:
	mvn spring-boot:run -pl payflow-reconciler
