# PayFlow: Distributed High-Throughput Payment Processing Engine

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.2-green.svg)](https://spring.io/projects/spring-boot)
[![gRPC](https://img.shields.io/badge/gRPC-1.65.1-blue.svg)](https://grpc.io/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue.svg)](https://www.postgresql.org/)
[![Kafka](https://img.shields.io/badge/Apache%20Kafka-7.6.0-red.svg)](https://kafka.apache.org/)
[![Redis](https://img.shields.io/badge/Redis-7-red.svg)](https://redis.io/)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

PayFlow is an enterprise-grade, distributed payment processing engine engineered in **Java 21** with **Spring Boot 3.3.x**, implementing **Hexagonal Architecture (Ports & Adapters)**, distributed **Saga Orchestration**, an **Immutable Double-Entry Bookkeeping Ledger**, and the **Transactional Outbox Pattern**.

---

## 🏛️ System Architecture Overview

```
                      +-----------------------------+
                      |   Client Application / Web  |
                      +-----------------------------+
                                     │
                             HTTP / JWT / JSON
                                     ▼
                      +-----------------------------+
                      |      payflow-gateway        | (Port 8080)
                      |  - JWT Auth & Token Filter  |
                      |  - Redis Token Bucket Limit |
                      +-----------------------------+
                           │          │          │
                     gRPC  │    gRPC  │    gRPC  │
             ┌─────────────┘          │          └─────────────┐
             ▼                        ▼                        ▼
+-------------------------+ +-------------------+ +-------------------------+
|     payflow-payment     | |  payflow-account  | |     payflow-ledger      |
|  (Port 8085 / gRPC 50051)| | (8086 / gRPC 50052)| | (Port 8087 / gRPC 50053)|
| - Saga Orchestrator     | | - Account Balance | | - Double-Entry Ledger   |
| - State Machine Engine  | | - 2-Phase Holds   | | - Immutable Entries     |
| - Transactional Outbox  | | - Atomic CAS & Lock| | - Real-time Balance Calc|
+-------------------------+ +-------------------+ +-------------------------+
             │                        │                        │
             └──────────────────┬─────┴────────────────────────┘
                                │ PostgreSQL 16 (ACID)
                                │ Redis 7 (Distributed Locks & Cache)
                                │ Apache Kafka 7.6.0 (Domain Events)
                                ▼
             ┌────────────────────────────────────────┐
             │                                        │
             ▼                                        ▼
+-------------------------+               +-------------------------+
|  payflow-notification   |               |   payflow-reconciler    |
|       (Port 8082)       |               |       (Port 8083)       |
| - Kafka Event Consumer  |               | - Scheduled Audit Job   |
| - Webhook Dispatcher    |               | - Invariant Validator   |
+-------------------------+               +-------------------------+
```

---

## ✨ Core Engineering Highlights

- **Distributed Saga Orchestration**: Coordinates multi-step money movement (Authorize Hold -> Debit Source Ledger -> Credit Destination Ledger -> Capture Hold -> Confirm Payment) with automated backward compensation, exponential backoff retries, dead-letter queue (DLQ) alerts, and background stranded saga recovery.
- **Double-Entry Accounting Invariant**: Immutable append-only ledger entries where `Sum(debits) + Sum(credits) == 0` is strictly enforced for every transaction.
- **Two-Phase Fund Reservations**: Atomic balance holds prevent overdrafts and race conditions during high-frequency concurrent checkout.
- **Transactional Outbox Pattern**: Guarantees zero lost domain events using atomic database transactions and `SELECT ... FOR UPDATE SKIP LOCKED` polling publishers.
- **High-Performance Concurrency**: Built with Java 21 Virtual Threads (`Loom`), Generational ZGC, and Redis distributed locks.
- **Full Observability**: OpenTelemetry distributed tracing (Jaeger), Micrometer metrics (Prometheus), structured JSON logging (Logback/Logstash), and pre-provisioned Grafana dashboards.

---

## 🚀 Quick Start Guide

### Prerequisites
- **Java 21 JDK** (Eclipse Temurin recommended)
- **Maven 3.9+**
- **Docker & Docker Compose**

### 1. Start Infrastructure & Microservices
```bash
# Start Postgres, Redis, Kafka, Zookeeper, Jaeger, Prometheus, Grafana
make docker-up
```

### 2. Compile & Build Project
```bash
# Generate Protobuf bindings and compile all 8 modules
make proto-gen
make compile

# Package executable JARs
make build
```

### 3. Seed Baseline Test Accounts
```bash
# Seeds System Reserve, Alice (10,000 INR), and Bob (5,000 INR)
make seed
```

### 4. Run Test Suite
```bash
# Run unit tests across all modules
make test-unit

# Run end-to-end multi-service flow & compensation tests
make test-e2e

# Run complete test verification
make test-all
```

---

## 📡 Service Port Catalog

| Service Name | HTTP / Actuator | gRPC Port | Description |
| :--- | :--- | :--- | :--- |
| **payflow-gateway** | `8080` / `8081` | — | API Gateway, JWT Authentication & Rate Limiting |
| **payflow-payment** | `8085` | `50051` | Payment Orchestration & Saga State Machine |
| **payflow-account** | `8086` | `50052` | Account Balances & Fund Reservation Holds |
| **payflow-ledger** | `8087` | `50053` | Immutable Double-Entry Ledger |
| **payflow-notification** | `8082` | — | Event Consumer & Notification Dispatcher |
| **payflow-reconciler** | `8083` | — | Continuous Ledger Reconciliation & Audit Worker |
| **PostgreSQL** | `5432` | — | Relational Store (ACID Transactions) |
| **Redis** | `6379` | — | Distributed Lock Manager & Caching |
| **Apache Kafka** | `9092` / `29092` | — | High-Throughput Event Streaming Broker |
| **Jaeger UI** | `16686` | `4317` (OTLP) | Distributed Tracing Dashboard |
| **Prometheus** | `9090` | — | Time-Series Metrics Scraper |
| **Grafana** | `3000` | — | Pre-configured System Observability Dashboards |

---

## 📖 Deep-Dive Architecture & Benchmark Documentation

Comprehensive engineering specifications are available in the [`docs/`](docs/) directory:
- [**Architecture & System Design (`docs/architecture.md`)**](docs/architecture.md):
  - Failure Mode & Recovery Matrix
  - CAP Theorem Analysis & CP vs AP Positioning
  - Kafka Partitioning & Ordering Guarantees
  - Saga State Machine Lifecycle & Compensation Model
  - Double-Entry Bookkeeping Mathematical Invariant
  - Transactional Outbox Pattern & Duplicate Prevention
- [**OpenJDK JMH Microbenchmark & Performance Report (`docs/BENCHMARK.md`)**](docs/BENCHMARK.md):
  - Sub-microsecond State Machine Transitions & Verification
  - Double-Entry Balance Invariant Generation (~830,000 TPS)
  - End-to-End Simulated Saga Pipeline Throughput and Latency (p50: 1.00 µs, p95: 3.71 µs, p99: 4.00 µs)
- **Dead Letter Queue (DLQ) & Admin Control**:
  - Secure `/api/v1/admin/dlq` inspection and `/reprocess` endpoints with atomic deduplication.
- **Observability & Alerting**:
  - 9-panel Grafana dashboard with pre-configured Prometheus alert rules for financial discrepancies, DLQ backlogs, and saga recovery spikes.

---

## 🛠️ Makefile Command Reference

Run `make help` for a complete list of developer targets:
```
  help                 Display this help message and target descriptions
  build                Clean compile and package all modules into executable JARs
  clean                Remove Maven target build artifacts across all modules
  compile              Compile all Java source files across all modules
  package              Package all modules and execute unit tests
  proto-gen            Generate Java source classes from Protocol Buffer definitions
  lint                 Perform static code verification and compilation checks
  test-unit            Run all JUnit 5 unit tests across the entire project
  test-integration     Run integration tests with real databases/testcontainers
  test-e2e             Run end-to-end multi-service lifecycle & compensation tests
  test-all             Execute complete test suite (unit, integration, and E2E)
  docker-up            Start all infrastructure and microservices in detached mode
  docker-down          Stop and remove all PayFlow containers and volumes
  docker-build         Build multi-stage Docker images for all 6 microservices
  docker-logs          Follow live logs from all running services
  docker-ps            List status and ports of all PayFlow containers
  seed                 Seed baseline test accounts (System, Alice, Bob)
  run-gateway          Run API Gateway service locally (Port 8080)
  run-payment          Run Payment Orchestration service locally (Port 8085 / gRPC 50051)
  run-account          Run Account Management service locally (Port 8086 / gRPC 50052)
  run-ledger           Run Double-Entry Ledger service locally (Port 8087 / gRPC 50053)
  run-notification     Run Notification service locally (Port 8082)
  run-reconciler       Run Reconciliation Worker service locally (Port 8083)
```

---

## 🛡️ Security & Production Best Practices

1. **Authentication & Authorization**: Stateless JWT verification via HMAC-SHA256 with constant-time token comparison.
2. **Idempotency**: All payment execution requests require an `Idempotency-Key` header with Redis distributed locks and persistent DB idempotency tables.
3. **Optimistic & Pessimistic Concurrency**: Optimistic JPA version locking on Payment entities and pessimistic `SELECT FOR UPDATE` on account balance modifications.
4. **Least-Privilege Containers**: Alpine JRE 21 execution under a non-root `payflow` system user.
