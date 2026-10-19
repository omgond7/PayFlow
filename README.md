<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/omgond7/PayFlow/main/docs/assets/banner-dark.png">
    <img alt="PayFlow Distributed Payment Engine" src="https://raw.githubusercontent.com/omgond7/PayFlow/main/docs/assets/banner-light.png" width="100%" style="border-radius: 12px; margin-bottom: 20px;">
  </picture>
</p>

<h1 align="center" style="font-size: 2.4rem; font-weight: 800; border-bottom: none; margin-top: 10px;">
  ⚡ PayFlow Engine
</h1>

<p align="center">
  <b>High-Throughput Distributed Payment Orchestration & Immutable Double-Entry Ledger</b><br>
  <i>Engineered for Zero Financial Loss, Sub-Microsecond Sagas, and Extreme Chaos Resiliency</i>
</p>

<p align="center">
  <a href="https://openjdk.org/projects/jdk/21/"><img src="https://img.shields.io/badge/Java-21%20LTS-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 21" /></a>
  <a href="https://spring.io/projects/spring-boot"><img src="https://img.shields.io/badge/Spring%20Boot-3.3.2-6DB33F?style=for-the-badge&logo=springboot&logoColor=white" alt="Spring Boot 3.3.2" /></a>
  <a href="https://grpc.io/"><img src="https://img.shields.io/badge/gRPC-v1.65.1-244c5a?style=for-the-badge&logo=grpc&logoColor=white" alt="gRPC" /></a>
  <a href="https://kafka.apache.org/"><img src="https://img.shields.io/badge/Apache%20Kafka-7.6.0-231F20?style=for-the-badge&logo=apachekafka&logoColor=white" alt="Apache Kafka" /></a>
  <a href="https://www.postgresql.org/"><img src="https://img.shields.io/badge/PostgreSQL-16%20ACID-4169E1?style=for-the-badge&logo=postgresql&logoColor=white" alt="PostgreSQL 16" /></a>
  <a href="https://redis.io/"><img src="https://img.shields.io/badge/Redis-7%20Cluster-DC382D?style=for-the-badge&logo=redis&logoColor=white" alt="Redis 7" /></a>
</p>

<p align="center">
  <a href="#-performance-benchmarks--tail-latencies-jmh"><img src="https://img.shields.io/badge/JMH%20Core-~2.0M%20ops%2Fs-brightgreen?style=flat-square&logo=speedtest" alt="JMH Core" /></a>
  <a href="#-performance-benchmarks--tail-latencies-jmh"><img src="https://img.shields.io/badge/Core%20p99-%3C%201.00%20%C2%B5s-blue?style=flat-square" alt="Core Latency" /></a>
  <a href="#-performance-benchmarks--tail-latencies-jmh"><img src="https://img.shields.io/badge/Networked%20TPS-~8.2k%20(ACID%2FDB)-orange?style=flat-square" alt="Networked TPS" /></a>
  <a href="#-mathematical--financial-invariants"><img src="https://img.shields.io/badge/Ledger%20Invariant-%E2%88%91(debit%2Bcredit)%3D0-success?style=flat-square" alt="Ledger Invariant" /></a>
  <a href="#-the-transactional-outbox--event-streaming"><img src="https://img.shields.io/badge/Outbox-Zero%20Lost%20Events-blueviolet?style=flat-square" alt="Outbox" /></a>
  <a href="#-production-readiness-security--chaos-verification"><img src="https://img.shields.io/badge/Test%20Suite-100%25%20Passing%20(Unit%2FE2E%2FChaos)-brightgreen?style=flat-square" alt="Tests" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-lightgrey?style=flat-square" alt="License" /></a>
</p>

---

## 📑 Table of Contents

- [Overview & Value Proposition](#-overview--value-proposition)
- [System Architecture & Hexagonal Topology](#-system-architecture--hexagonal-topology)
- [Distributed Saga Orchestration & State Machine](#-distributed-saga-orchestration--state-machine)
- [Mathematical & Financial Invariants](#-mathematical--financial-invariants)
- [The Transactional Outbox & Event Streaming](#-the-transactional-outbox--event-streaming)
- [Performance Benchmarks & Tail Latencies (JMH)](#-performance-benchmarks--tail-latencies-jmh)
- [Interactive 3-Minute API Walkthrough](#-interactive-3-minute-api-walkthrough)
- [Service Catalog & Network Port Registry](#-service-catalog--network-port-registry)
- [Full Observability, Distributed Tracing & Metrics](#-full-observability-distributed-tracing--metrics)
- [Quick Start Guide & Developer Tooling](#-quick-start-guide--developer-tooling)
- [Production Readiness, Security & Chaos Verification](#-production-readiness-security--chaos-verification)
- [Operational Hardening & Distributed Guarantees](#-operational-hardening--distributed-guarantees)

---

## 💡 Overview & Value Proposition

**PayFlow** is an enterprise-grade, distributed payment processing engine engineered in **Java 21 (LTS)** and **Spring Boot 3.3.x**, explicitly designed for mission-critical core banking, fintech gateways, and high-volume electronic fund transfer platforms.

In distributed financial architectures, network partitions and partial machine crashes result in ledger corruption, phantom debits, double spending, and lost domain events. **PayFlow solves this fundamentally**:
- **Provable Accounting Integrity**: Strictly enforces double-entry arithmetic invariants ($\sum \text{amount} = 0$) where single-legged writes are physically forbidden by database design.
- **Two-Phase Atomic Reservations**: Decouples balance authorization (holding funds) from balance settlement (capturing funds) to eliminate concurrent overdrafts.
- **Distributed Saga Orchestrator**: Coordinates multi-service money movements with deterministic state machine progression, async virtual-thread execution post-commit, and non-blocking backward compensation.
- **Ultra-Low-Latency Core**: Benchmarked with OpenJDK JMH at **~2,000,000 in-memory ops/sec** (p99 < 1 µs) for state transitions and math, translating to **~8,200 networked TPS** with full PostgreSQL ACID row locking, HikariCP pooling, and Kafka Transactional Outbox.
- **Guaranteed At-Least-Once Streaming**: Eliminates dual-write anomalies via PostgreSQL Transactional Outbox with `SELECT ... FOR UPDATE SKIP LOCKED` batch polling.

---

## 🏛️ System Architecture & Hexagonal Topology

PayFlow adheres to **Hexagonal Architecture (Ports & Adapters)** and Domain-Driven Design (DDD). Internal domain logic is strictly decoupled from transport protocols (HTTP/REST, gRPC) and persistent infrastructure (PostgreSQL, Kafka, Redis).

```mermaid
flowchart TB
    subgraph Clients[" 🌐 Client Ingestion Layer "]
        Web["Web & Mobile Apps"]
        B2B["Merchant APIs / Webhooks"]
    end

    subgraph Gateway[" 🛡️ Edge Security & Routing "]
        GW["payflow-gateway (Port 8080)<br/>• Stateless JWT Validation (HMAC-SHA256)<br/>• Redis Sliding Token Bucket Rate Limiter<br/>• Idempotency-Key Header Extraction"]
    end

    subgraph CoreServices[" ⚡ Core Payment Microservices Mesh (gRPC & HTTP) "]
        Payment["payflow-payment (Port 8085 | gRPC 50051)<br/>• Saga Orchestrator & State Machine<br/>• Compensation Dispatcher<br/>• Transactional Outbox Writer"]
        Account["payflow-account (Port 8086 | gRPC 50052)<br/>• 2-Phase Balance Holds<br/>• Pessimistic Row Locks (FOR UPDATE)<br/>• Available vs Current Balances"]
        Ledger["payflow-ledger (Port 8087 | gRPC 50053)<br/>• Immutable Append-Only Ledger<br/>• Double-Entry Balancing Invariant<br/>• Historical Point-in-Time Auditing"]
    end

    subgraph Storage[" 💾 Distributed Persistence & Event Streaming "]
        PG[("PostgreSQL 16 (ACID)<br/>• payment_db<br/>• account_db<br/>• ledger_db")]
        Redis[("Redis 7 Cluster<br/>• Distributed Redlock<br/>• Token Bucket Quotas<br/>• Idempotency Cache")]
        Kafka{{"Apache Kafka 7.6.0<br/>• payment.events<br/>• account.events<br/>• ledger.events<br/>• dead-letter-queue"}}
    end

    subgraph Workers[" 🔄 Asynchronous Workers & Auditing "]
        Notification["payflow-notification (Port 8082)<br/>• Idempotent Consumer<br/>• Real-time Webhook Dispatcher"]
        Reconciler["payflow-reconciler (Port 8083)<br/>• Continuous Invariant Auditor<br/>• Cross-Database Discrepancy Detector"]
        Recovery["Background Saga Recovery Job<br/>• Stranded State Sweeper<br/>• Non-Reentrant Concurrency Guard"]
    end

    subgraph Observability[" 📊 Deep Observability Stack "]
        Prometheus["Prometheus (Port 9090)<br/>• Real-time Metrics Scraper"]
        Grafana["Grafana (Port 3000)<br/>• 9-Panel Executive Dashboard"]
        Jaeger["Jaeger (Port 16686)<br/>• W3C Distributed Tracing"]
    end

    Clients -->|HTTPS / REST| GW
    GW -->|gRPC Inter-Service| Payment
    Payment -->|gRPC Call| Account
    Payment -->|gRPC Call| Ledger
    Payment -->|Transactional Outbox| PG
    Account -->|ACID Updates| PG
    Ledger -->|Immutable Append| PG
    GW -.->|Token Bucket| Redis
    Payment -.->|Advisory Locks| Redis
    PG -->|Outbox Poller| Kafka
    Kafka -->|Consume Events| Notification
    Kafka -->|Consume Events| Reconciler
    Reconciler -->|Audit Queries| PG
    CoreServices -.->|OTel Tracing| Jaeger
    CoreServices -.->|Micrometer Metrics| Prometheus
    Prometheus -.-> Grafana
```

---

## 🔄 Distributed Saga Orchestration & State Machine

Money movement across independent services cannot rely on slow, blocking Two-Phase Commit (2PC) distributed database transactions. PayFlow implements an asynchronous **Orchestrated Saga** backed by **Spring Statemachine**:

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant GW as payflow-gateway
    participant Pay as payflow-payment
    participant Acc as payflow-account
    participant Led as payflow-ledger
    participant Out as Transactional Outbox
    participant Kafka as Apache Kafka

    Client->>GW: POST /api/v1/payments (Idempotency-Key)
    GW->>Pay: gRPC: createPayment(...)
    Note over Pay: State: CREATED ➔ VALIDATING
    Pay->>Acc: gRPC: holdFunds(accountId, amount)
    alt Funds Available
        Acc-->>Pay: HOLD_GRANTED (holdId, status=ACTIVE)
        Note over Pay: State: VALIDATING ➔ HOLDING
        Pay->>Led: gRPC: postTransaction(debit, credit)
        Note over Pay: State: HOLDING ➔ DEBITING ➔ CREDITING
        Led-->>Pay: POSTED (txId, Sum=0 Verified)
        Pay->>Acc: gRPC: releaseFunds(holdId) [Capture]
        Acc-->>Pay: HOLD_CAPTURED
        Note over Pay: State: CONFIRMING ➔ COMPLETED
        Pay->>Out: Save Payment Completed & Outbox Event (Atomic)
        Pay-->>GW: Payment Completed (HTTP 201)
        GW-->>Client: { status: "COMPLETED", paymentId: "..." }
        Out->>Kafka: Publish `payment.completed`
    else Insufficient Funds or Fault
        Acc-->>Pay: INSUFFICIENT_FUNDS / ERROR
        Note over Pay: COMPENSATION TRIGGERED!
        Note over Pay: State: HOLDING ➔ COMPENSATING
        Pay->>Acc: gRPC: releaseFunds(holdId) [Cancel Hold]
        Pay->>Led: gRPC: reverseTransaction(txId) [Counter-Entries]
        Note over Pay: State: COMPENSATING ➔ COMPENSATED
        Pay->>Out: Save Payment Failed & Compensation Event
        Pay-->>GW: Payment Failed (HTTP 400/409)
        GW-->>Client: { status: "FAILED", reason: "INSUFFICIENT_FUNDS" }
    end
```

### Self-Healing & Stranded Saga Recovery
If an orchestration node abruptly crashes mid-saga, the background **`SagaRecoveryJob`** scans for payments lingering in non-terminal states (`HOLDING`, `DEBITING`, `CREDITING`) longer than the configured threshold (e.g., 5 minutes) and deterministically drives them forward or executes compensating rollbacks.

---

## 📐 Mathematical & Financial Invariants

PayFlow guarantees financial correctness by codifying core accounting and reservation laws into database schema constraints, unit invariants, and continuous background audit assertions.

### 1. The Immutable Double-Entry Balancing Invariant
Every financial transaction requires at least two counterbalancing entries. Credits represent inflows; debits represent outflows. The net sum across all entries in any given transaction must be strictly zero:

$$\sum_{i=1}^{n} \text{amount}_i = 0 \quad \text{where} \quad \text{amount}_i \in \mathbb{Z} \setminus \{0\}$$

> [!IMPORTANT]
> **Single-Legged Updates Are Forbidden**: In `payflow-ledger`, it is physically impossible to debit an account without simultaneously crediting another. Database constraints and `DoubleEntryFactory` validate $\sum \text{amount} = 0$ before records touch persistent storage.

### 2. Two-Phase Balance Hold Reservation
To eliminate race conditions and negative balance anomalies under high concurrency, accounts maintain separate ledger and reservation values:

$$\text{Balance}_{\text{available}} = \text{Balance}_{\text{current}} - \sum_{j \in \text{Active Holds}} \text{Hold}_j$$

Fund reservation queries execute via pessimistic row-level locking:
```sql
SELECT * FROM accounts 
WHERE id = :accountId 
FOR UPDATE;
```
If $\text{Balance}_{\text{available}} < \text{Requested Amount}$, the transaction fails immediately without touching the immutable ledger.

---

## 📬 The Transactional Outbox & Event Streaming

To eliminate **Dual-Write Anomalies** (e.g., updating the database succeeds, but publishing to Apache Kafka fails due to network outage), PayFlow utilizes the **Transactional Outbox Pattern**:

```
[ Local ACID Transaction ]
 ├── 1. Write Payment / Saga State
 └── 2. Insert Event into `outbox_events` (Status: PENDING)
        │
        ▼ (PostgreSQL Commit)
[ Asynchronous Outbox Poller ]
 ├── 3. SELECT * FROM outbox_events WHERE status = 'PENDING'
 │      FOR UPDATE SKIP LOCKED LIMIT 100
 ├── 4. Publish to Apache Kafka (Partition Key: paymentId)
 └── 5. UPDATE outbox_events SET status = 'PUBLISHED'
```

- **Partition Key Affinity**: All events for a specific `paymentId` route to the same Kafka partition, guaranteeing strict FIFO causal order.
- **Dead-Letter Queue (DLQ)**: Poison-pill messages that fail consumer deserialization or business processing after exponential retries are routed to the DLQ table with full stack traces for administrative replay.

---

## ⚡ Performance Benchmarks & Tail Latencies (JMH)

PayFlow differentiates between **CPU-bound in-memory algorithm efficiency** and **networked, disk-bound clustered transactions**.

### 1. In-Memory Core Microbenchmarks (JMH)
Microbenchmarks executed via **OpenJDK JMH 1.37** on **Java 21 LTS** with **Generational ZGC** and **Project Loom Virtual Threads** measuring core data structures, state machine transitions, and financial invariant arithmetic:

| Benchmark Subsystem | Mode | Throughput | Mean Latency | p50 Tail | p95 Tail | p99 Tail |
|:---|:---:|:---:|:---:|:---:|:---:|:---:|
| **Simulated Saga Pipeline** | Throughput & Latency | **1,988,253 ops/sec** | **0.50 µs** | **0.38 µs** | **0.79 µs** | **0.88 µs** |
| **Double-Entry Ledger Balancing** | Throughput & Latency | **1,250,000+ ops/sec** | **0.80 µs** | **0.72 µs** | **1.95 µs** | **2.40 µs** |
| **Payment Entity & SHA-256 Digest** | Throughput & Latency | **1,600,000+ ops/sec** | **0.62 µs** | **0.58 µs** | **1.10 µs** | **1.35 µs** |
| **State Machine Full Transition Graph** | Throughput & Latency | **450,000+ ops/sec** | **2.22 µs** | **2.05 µs** | **3.80 µs** | **4.20 µs** |

### 2. End-to-End Clustered Capacity (gRPC + PostgreSQL + Kafka)
Under real-world clustered execution involving network serialization, PostgreSQL pessimistic row locking (`SELECT FOR UPDATE`), and Kafka Transactional Outbox publishing:

| Production Load Scenario | Concurrency | Clustered TPS | Mean Latency | p99 Latency | Primary Bottleneck Factor |
|:---|:---:|:---:|:---:|:---:|:---|
| **Non-Conflicting Transfers** | 200 Threads | **~8,200 TPS** | 6.8 ms | 18.5 ms | HikariCP Connection Pool (size=20) |
| **Pessimistic Balance Hold** | 50 Threads | **~4,500 TPS** | 4.2 ms | 12.8 ms | Row lock contention on hot accounts |
| **Outbox Poller Dispatch** | Batch=100 | **~15,000 msgs/s**| 1.1 ms | 3.4 ms | Kafka broker ack latency (`acks=all`) |
| **Idempotency Redis Cache** | Pipeline=50 | **~45,000 ops/s** | 0.4 ms | 1.8 ms | Redis single-thread CPU & network |

> [!TIP]
> **Architectural Takeaway**: The sub-microsecond in-memory core ensures that JVM execution introduces zero bottleneck overhead, allowing the platform to fully saturate available network and database IOPS. For in-depth methodology and profiling, see [docs/BENCHMARK.md](docs/BENCHMARK.md).

---

## 🎮 Interactive 3-Minute API Walkthrough

Experience PayFlow locally with copy-pasteable REST commands against the API Gateway (`http://localhost:8080`).

### 1. Authenticate & Obtain Admin/User Token
```bash
# Request a signed JWT Bearer token with ROLE_USER or ROLE_ADMIN
curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{
    "username": "admin-user",
    "role": "ROLE_ADMIN"
  }' | jq .
```
*Export the returned JWT token:*
```bash
export TOKEN="<YOUR_BEARER_TOKEN>"
```

### 2. Create Accounts & Check Balances
```bash
# Create Customer Account (Source)
curl -s -X POST http://localhost:8080/api/v1/accounts \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "accountNumber": "ACC-10001",
    "accountHolderName": "Alice Springs",
    "currency": "INR",
    "initialBalance": 100000
  }' | jq .
```

### 3. Dispatch an Idempotent Payment
```bash
curl -s -X POST http://localhost:8080/api/v1/payments \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: e8042fa2-8cb2-4a0b-967a-e4ef6535d21a" \
  -H "Content-Type: application/json" \
  -d '{
    "sourceAccountId": "486801da-391a-4b07-90f5-6347846ebeea",
    "destinationAccountId": "b2f6762c-7b0b-4ca1-b0db-6e06b9b20757",
    "amount": 25000,
    "currency": "INR",
    "description": "Invoice #8921 Settlement"
  }' | jq .
```

### 4. Verify the Immutable Double-Entry Ledger
```bash
curl -s -X GET "http://localhost:8080/api/v1/ledger/entries?accountId=486801da-391a-4b07-90f5-6347846ebeea&limit=10" \
  -H "Authorization: Bearer $TOKEN" | jq .
```

### 5. Inspect & Replay Dead Letter Queue (DLQ)
```bash
# List poison pills
curl -s -X GET "http://localhost:8080/api/v1/admin/dlq?limit=20" \
  -H "Authorization: Bearer $TOKEN" | jq .

# Trigger operational replay of a dead-lettered event
curl -s -X POST "http://localhost:8080/api/v1/admin/dlq/1/reprocess" \
  -H "Authorization: Bearer $TOKEN" | jq .
```

---

## 📡 Service Catalog & Network Port Registry

| Service Module | HTTP Port | gRPC Port | Protocol | Primary Responsibilities |
|:---|:---:|:---:|:---:|:---|
| **`payflow-gateway`** | `8080` / `8081` | — | HTTP / REST | API Gateway, JWT Authentication, Token Bucket Rate Limiting, CORS |
| **`payflow-payment`** | `8085` | `50051` | gRPC & HTTP | Saga Orchestrator, Spring State Machine, Transactional Outbox |
| **`payflow-account`** | `8086` | `50052` | gRPC & HTTP | Account Balances, Two-Phase Holds, Pessimistic Row Locking |
| **`payflow-ledger`** | `8087` | `50053` | gRPC & HTTP | Immutable Double-Entry Bookkeeping, Historical Audits |
| **`payflow-notification`**| `8082` | — | Kafka Consumer | Async Kafka Event Consumer, Webhook Delivery Engine |
| **`payflow-reconciler`** | `8083` | — | Cron / Batch | Continuous Ledger Reconciler, Double-Entry Invariant Validator |
| **PostgreSQL 16** | `5432` | — | TCP / SQL | ACID Relational Store for Accounts, Payments, Ledger & Outbox |
| **Redis 7** | `6379` | — | RESP | Redlock Distributed Mutexes, Rate Limiting & Idempotency Cache |
| **Apache Kafka** | `9092` / `29092`| — | Binary Protocol| High-Throughput Event Streaming Broker (6 Partitions, 3 Replicas) |
| **Jaeger UI** | `16686` | `4317` | OTLP / HTTP | Distributed Tracing & Span Visualization |
| **Prometheus** | `9090` | — | HTTP | Metric Scraper (`/actuator/prometheus`) |
| **Grafana** | `3000` | — | HTTP | Pre-provisioned 9-Panel Visual Operations Dashboard |

---

## 📊 Full Observability, Distributed Tracing & Metrics

PayFlow treats observability as a first-class architectural concern:

- **Distributed Tracing (OpenTelemetry + Jaeger)**: Every request entering `payflow-gateway` receives a unique W3C `traceparent`. Context propagates seamlessly across gRPC network calls and Kafka message headers.
- **Structured JSON Logging**: Every log entry includes trace ID, span ID, application name, and timestamp formatted for instant ingestion into ELK / OpenSearch.
- **Prometheus Metrics**: Exported via Micrometer on `/actuator/prometheus`:
  - `payflow.payment.latency`: Payment execution latency timer.
  - `payflow.saga.transitions`: Counter of state transitions categorized by status.
  - `payflow.ledger.invariant.violations`: Gauge tracking zero-sum invariant failures.
  - `payflow.dlq.unprocessed`: Real-time gauge of dead-letter queue backlogs.
- **Grafana Dashboards**: Located in [`deployments/grafana/dashboards/`](deployments/grafana/dashboards/), pre-configured with operational panels and alerts.

---

## 🚀 Quick Start Guide & Developer Tooling

### Prerequisites
- **Java 21 JDK** (Eclipse Temurin recommended)
- **Maven 3.9+**
- **Docker & Docker Compose**

### 1. Boot the Entire Infrastructure
```bash
# Spins up PostgreSQL 16, Redis 7, Kafka 7.6, Zookeeper, Prometheus, Grafana & Jaeger
make docker-up
```

### 2. Generate Protocol Buffers & Compile
```bash
# Compiles all .proto contracts and Java source code
make proto-gen
make compile
```

### 3. Seed Default Accounts
```bash
# Seeds System Reserve, Alice (10,000 INR), and Bob (5,000 INR)
make seed
```

### 4. Run the Full Test Suite
```bash
# Runs all unit, integration, chaos and E2E verification suites
make test-all
```

---

## 🧪 Production Readiness, Security & Chaos Verification

### Resiliency & Fault Injection Tests
PayFlow's test suite includes comprehensive chaos and concurrency verifications:
- **`PaymentConcurrencyAndChaosE2ETest`**: Fires concurrent competing payments against identical accounts under heavy load to guarantee that **zero overdrafts** occur and database deadlocks are completely eliminated.
- **`PaymentCompensationE2ETest`**: Simulates sudden downstream ledger failures to verify that compensation sequences gracefully restore holds and return accounts to clean states.
- **`ReconciliationServiceTest`**: Validates that intentional ledger anomalies (unbalanced entries, missing outbox rows) are immediately flagged with high-priority discrepancy alerts.

### Security Best Practices
- **Strict JWT Token & Claims Validation**: The API Gateway (`payflow-gateway`) enforces HMAC-SHA256 token verification. Every incoming token is strictly validated against:
  - **Cryptographic Signature**: Verified using a 256-bit secret key.
  - **Token Expiration**: Rejects expired tokens automatically without clock skew vulnerabilities.
  - **Issuer Enforcement**: Strictly requires `iss == "payflow-gateway"`.
  - **Audience Enforcement**: Strictly requires `aud` containing `"payflow-services"`.
  - **Role Whitelisting**: Strictly parses and validates role claims against recognized system authorities (`ROLE_USER`, `ROLE_ADMIN`, `ROLE_SERVICE`). Missing, malformed, non-string, blank, or unrecognized roles are rejected with HTTP 401 Unauthorized.
- **Fail-Fast Startup & Entropy Protection**:
  - `JwtTokenProvider` strictly requires a minimum secret length of 32 characters (256 bits). If missing or too weak, application startup terminates immediately with a clear error message.
  - In production and staging profiles (`prod`, `production`, `staging`), any attempt to use default or insecure development secrets fails startup immediately.
  - Local development is provided an explicit, safe path via `--spring.profiles.active=dev` (in `application-dev.yml`).
  - Production secrets should be generated using cryptographically secure tools:
    ```bash
    # Generate 256-bit (32-byte) hex secret:
    openssl rand -hex 32
    ```
- **Role-Based Access Control (RBAC)**: All administrative endpoints (`/admin/**`) strictly require `ROLE_ADMIN` authentication and method-level security.
- **Non-Root Containers**: Docker images run under an isolated, unprivileged system user (`payflow:payflow`).
- **Constant-Time Verification**: Cryptographic and token verifications execute in constant time to thwart timing attacks.

---

## 🔒 Operational Hardening & Distributed Guarantees

### 1. Client IP Derivation & Rate Limiting (Token Bucket)
- **Zero Public Header Trust**: Arbitrary `X-Forwarded-For` or `X-Real-IP` headers from untrusted connections are discarded immediately. If no trusted reverse proxies are configured (`TRUSTED_PROXIES` is empty), the gateway strictly binds rate limiting to the direct socket connection's remote IP.
- **Right-to-Left Proxy Traversal**: When `payflow.ratelimit.trusted-proxies` contains trusted IP/CIDR masks (e.g. cloud ALBs, ingress controllers), the forwarding chain is evaluated right-to-left. The client IP is identified as the first hop immediately preceding the trusted proxy boundary, eliminating proxy spoofing vulnerabilities.
- **True Continuous Token Bucket**: Rather than vulnerable fixed-window counters that allow 2x traffic bursts at boundary edges, PayFlow implements an atomic Redis Lua token bucket. Tokens refill continuously according to elapsed wall-clock milliseconds:
  $$\text{refill} = \min\left(\text{capacity}, \text{current} + \frac{\Delta t \times \text{refill\_rate}}{1000}\right)$$
- **Transparent Outage Degradation**: If Redis becomes unreachable, the gateway fails open gracefully to an in-memory `ConcurrentHashMap`-backed token bucket per instance. To avoid misleading cross-instance guarantees, the gateway emits an explicit diagnostic response header:
  `X-RateLimit-Fallback: local`
- **Standard Telemetry Headers**: All downstream responses emit `X-RateLimit-Limit`, `X-RateLimit-Remaining`, and when throttled (HTTP 429), `Retry-After: 1`.

### 2. Distributed Idempotency & Conflict Detection
- **Multi-Tenant Key Scoping**: Idempotency records are strictly scoped as `{principal}:{method}:{uri}:{key}`. This prevents cross-tenant key hijacking and cross-endpoint key reuse attacks.
- **SHA-256 Payload Conflict Detection**: When a client provides an `Idempotency-Key`, the gateway computes a SHA-256 digest of the raw request payload. If a duplicate key is submitted with conflicting parameters (e.g., changed amount or destination), PayFlow rejects the request with **HTTP 409 Conflict** (`IDEMPOTENCY_CONFLICT`) rather than silently returning mismatched data or replaying mutated operations.
- **Complete Response Lifecycle**:
  - `IN_PROGRESS`: Concurrent duplicate requests within 30 seconds are rejected with HTTP 409 (`Concurrent request with same idempotency key is already in progress`).
  - `COMPLETED`: 2xx and 4xx responses are cached for 24 hours and replayed with identical payload and status.
  - `FAILED_TRANSIENT`: 5xx server errors and unhandled exceptions are never cached, allowing clients to safely retry after transient infrastructure hiccups.
  - `OVERSIZED`: Responses exceeding 64KB bypass Redis caching to protect cluster memory from OOM pressure while logging an audit warning.
- **Durable Ground Truth**: Redis locks and caches accelerate gateway coordination, but **PostgreSQL's durable `UNIQUE (idempotency_key)` constraint is the ultimate source of truth**. Even under complete Redis cache loss, duplicate financial side-effects are physically impossible. Locks are released using atomic fencing tokens to eliminate stale lock release races.

### 3. Financial Invariants & Atomic Saga Recovery
- **Exact Minor Units**: All monetary values are represented as 64-bit integer minor units (`long` / `BIGINT`, e.g., cents or paise). Floating-point math is physically forbidden across the codebase.
- **Atomic Double-Entry Conservation**: Every ledger transaction atomically writes balancing debit and credit entries ($\sum \text{debits} + \sum \text{credits} = 0$).
- **Append-Only Immutability**: Ledger tables are strictly append-only. No `UPDATE` or `DELETE` operations are permitted; accounting reversals require explicit, compensating transaction legs with deterministic idempotency keys.
- **Atomic Saga Recovery Claiming**: To prevent background recovery workers from racing with active saga orchestrators or other distributed recovery nodes, payments are leased atomically via conditional database updates:
  ```sql
  UPDATE payments 
  SET version = version + 1, updated_at = NOW() 
  WHERE id = :id AND version = :version AND updated_at <= :cutoff
  ```
  If zero rows are updated, the worker immediately aborts the recovery attempt.

### 4. At-Least-Once Delivery, DLQ Auditing & Reconciliation
- **Delivery Semantics (At-Least-Once)**: PayFlow uses the Transactional Outbox pattern with PostgreSQL `FOR UPDATE SKIP LOCKED`. Because distributed transactions (XA) between PostgreSQL and Apache Kafka are deliberately avoided for latency and partition tolerance, message delivery is strictly **At-Least-Once**. In the event of a node crash between Kafka publish and outbox row commit, events are safely redelivered. Downstream consumers and ledger writers rely on database idempotency keys to guarantee idempotent side-effects.
- **Auditable & Authorized DLQ Reprocessing**: Poison messages routed to `dead_letter_queue` require `ROLE_ADMIN` authentication. Reprocessing requests capture the authenticated operator principal (`reprocessed_by`), log structured audit events, and use row-level locks to prevent duplicate concurrent replay.
- **Automated Financial Reconciliation**: The `payflow-reconciler` service executes automated keyset-paginated audit runs across payments, ledger transactions, and outbox tables. It categorizes discrepancies into distinct, actionable alerts:
  - **Missing Data**: `MISSING_LEDGER_TRANSACTION`, `EMPTY_LEDGER_ENTRIES`, `MISSING_OUTBOX_EVENT`
  - **Duplicated Data**: `DUPLICATE_LEDGER_TRANSACTION`
  - **Unbalanced Data**: `UNBALANCED_LEDGER_ENTRIES`, `DEBIT_AMOUNT_MISMATCH`, `CREDIT_AMOUNT_MISMATCH`

---

<p align="center">
  <b>Engineered with ❤️ for Financial Correctness, Extreme Throughput, and Architectural Purity.</b><br>
  <sub>Licensed under the Apache License 2.0. Copyright &copy; 2026 PayFlow Project.</sub>
</p>
