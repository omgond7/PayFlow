.PHONY: all build test-unit test-integration test-e2e test-race lint proto-gen docker-up docker-down migrate-up migrate-down

all: build

build:
	@echo "TODO: build"

test-unit:
	@echo "TODO: test-unit"

test-integration:
	@echo "TODO: test-integration"

test-e2e:
	@echo "TODO: test-e2e"

test-race:
	@echo "TODO: test-race"

lint:
	@echo "TODO: lint"

proto-gen:
	@echo "TODO: proto-gen"

docker-up:
	docker compose -f deployments/docker-compose.yml up -d

docker-down:
	docker compose -f deployments/docker-compose.yml down -v

migrate-up:
	@echo "TODO: migrate-up"

migrate-down:
	@echo "TODO: migrate-down"
