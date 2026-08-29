.PHONY: all build clean test-unit test-integration test-e2e test lint proto-gen docker-up docker-down migrate-up migrate-down migrate-reset run-gateway run-payment run-account run-ledger run-notification run-reconciler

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
	@echo "Applying Flyway database migrations..."
	mvn compile -pl payflow-payment,payflow-account,payflow-ledger

migrate-down:
	@echo "⚠️ WARNING: Dropping all PayFlow local development database tables and custom types..."
	docker exec -i $$(docker ps -q -f name=postgres) psql -U payflow -d payflow_dev -c "DROP TABLE IF EXISTS ledger_entries, ledger_transactions, holds, accounts, saga_steps, payments, outbox_events, dead_letter_queue, flyway_schema_history CASCADE; DROP TYPE IF EXISTS payment_status, saga_step_status, account_status, account_type, hold_status CASCADE;"

migrate-reset: migrate-down migrate-up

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
