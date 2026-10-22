<p align="center">
  <img src="docs/assets/banner.svg" alt="PayFlow — Mission-Critical Distributed Payments &amp; Settlement Engine" width="100%">
</p>

<p align="center">
  <a href="https://openjdk.org/projects/jdk/21/"><img src="https://img.shields.io/badge/Java-21_LTS-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 21"></a>
  <a href="https://spring.io/projects/spring-boot"><img src="https://img.shields.io/badge/Spring_Boot-3.3-6DB33F?style=for-the-badge&logo=springboot&logoColor=white" alt="Spring Boot"></a>
  <a href="https://grpc.io/"><img src="https://img.shields.io/badge/gRPC-Protobuf-244C5A?style=for-the-badge&logo=grpc&logoColor=white" alt="gRPC"></a>
  <a href="https://kafka.apache.org/"><img src="https://img.shields.io/badge/Apache_Kafka-Events-231F20?style=for-the-badge&logo=apachekafka&logoColor=white" alt="Kafka"></a>
  <a href="https://www.postgresql.org/"><img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=for-the-badge&logo=postgresql&logoColor=white" alt="PostgreSQL"></a>
  <a href="https://redis.io/"><img src="https://img.shields.io/badge/Redis-7-DC382D?style=for-the-badge&logo=redis&logoColor=white" alt="Redis"></a>
  <a href="https://www.docker.com/"><img src="https://img.shields.io/badge/Docker-Compose-2496ED?style=for-the-badge&logo=docker&logoColor=white" alt="Docker"></a>
</p>

<p align="center">
  <a href=".github/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/omgond7/PayFlow/ci.yml?branch=main&style=flat-square&label=CI" alt="CI"></a>
  <img src="https://img.shields.io/badge/microservices-6-8b5cf6?style=flat-square" alt="6 services">
  <img src="https://img.shields.io/badge/tests-438_%40Test_methods-22c55e?style=flat-square" alt="Tests">
  <img src="https://img.shields.io/badge/ledger-%CE%A3_amount_%3D_0-10b981?style=flat-square" alt="Ledger invariant">
  <img src="https://img.shields.io/badge/money-BIGINT_minor_units-0ea5e9?style=flat-square" alt="Minor units">
  <img src="https://img.shields.io/badge/delivery-at--least--once_%2B_idempotent-f59e0b?style=flat-square" alt="Delivery">
</p>

<p align="center">
  <b>PayFlow moves money between accounts across independent services and makes sure none of it gets lost on the way.</b><br>
  <sub>Orchestrated sagas · two-phase fund holds · append-only double-entry ledger · transactional outbox · continuous reconciliation</sub>
</p>

<p align="center">
  <a href="#-architecture">Architecture</a> ·
  <a href="#-the-payment-saga">Saga</a> ·
  <a href="#-correctness-guarantees">Guarantees</a> ·
  <a href="#-edge-security">Security</a> ·
  <a href="#-benchmarks">Benchmarks</a> ·
  <a href="#-quick-start">Quick start</a> ·
  <a href="#-api-tour">API</a> ·
  <a href="#-engineering-decisions">Decisions</a>
</p>

---

## 🎯 What problem this solves

A payment touches several systems: the payer's balance, the payee's balance, an accounting ledger, and downstream notifications. In a distributed system any of them can fail halfway through. The usual results are **phantom debits** (money leaves but never arrives), **double spends** (a retried request charges twice), **lost events** (the database committed but Kafka never heard about it) and **ledgers that don't balance**.

PayFlow is built around making each of those failures impossible or detectable:

| Failure mode | How PayFlow prevents it |
|:---|:---|
| Partial transfer after a crash | **Orchestrated saga** with persisted steps, reverse-order **compensation**, and a **recovery job** that resumes stuck payments |
| Two concurrent payments overdraw an account | **Two-phase holds** on a `SELECT … FOR UPDATE` row lock; *available = balance − active holds* |
| Client retries cause a double charge | **Idempotency keys**: Redis fast path + `UNIQUE (idempotency_key)` in Postgres as ground truth; SHA-256 payload fingerprint rejects mismatched replays |
| DB commit succeeds, Kafka publish fails | **Transactional outbox**, polled with `FOR UPDATE SKIP LOCKED` so multiple pollers never double-publish a row |
| Money created or destroyed by a bug | **Double-entry ledger**: every transaction's entries must sum to zero, rows are append-only, amounts are `BIGINT` minor units |
| Silent drift between services | **Reconciler** cross-checks payments ↔ ledger ↔ outbox and classifies every mismatch |

---

## 🧠 Engineering skills demonstrated

<table>
<tr>
<td width="50%" valign="top">

**Distributed systems**
- Orchestration-based saga with compensation and crash recovery
- Lease-based recovery claims (optimistic `version` CAS) so workers never race
- Transactional outbox, at-least-once delivery, idempotent consumers
- Kafka partition keying for per-payment ordering, plus a dead-letter queue with audited replay
- Circuit breakers, retries and deadlines on every gRPC hop (Resilience4j)

**Data and consistency**
- Double-entry accounting invariant enforced in the domain layer
- Pessimistic locking for balances, optimistic locking for payment state
- Schema-per-service in Postgres, each with its own Flyway history; enums, `CHECK` constraints, partial indexes
- CP core (payments, accounts, ledger) vs. AP edge (notifications), chosen on purpose

</td>
<td width="50%" valign="top">

**Backend craft**
- Hexagonal architecture (ports and adapters) in every service
- Contract-first gRPC APIs from `.proto` files, REST at the edge
- Spring Statemachine payment lifecycle with explicit legal transitions
- Java 21 virtual threads for saga execution
- Consistent error model mapped to both HTTP and gRPC status codes

**Production readiness**
- JWT auth with issuer, audience and role validation, plus fail-fast secret entropy checks
- Atomic Redis Lua token bucket with spoof-resistant client-IP derivation
- OpenTelemetry tracing → Jaeger; Micrometer → Prometheus → a 9-panel Grafana dashboard
- Structured JSON logs, health indicators for DB, Redis and Kafka
- 4-stage GitHub Actions CI, multi-stage Dockerfiles, non-root containers, JMH benchmarks

</td>
</tr>
</table>

---

## 🏛 Architecture

Six Spring Boot services, each with its own hexagonal core. Services talk **gRPC synchronously** on the money path and **Kafka asynchronously** for everything that can be eventually consistent.

```mermaid
flowchart LR
    client(["Client / Merchant"])

    subgraph edge["Edge"]
        gw["<b>payflow-gateway</b><br/>:8080 REST<br/>JWT · rate limit · idempotency"]
    end

    subgraph core["Money path (CP)"]
        pay["<b>payflow-payment</b><br/>:8085 · gRPC :50051<br/>saga orchestrator"]
        acc["<b>payflow-account</b><br/>:8086 · gRPC :50052<br/>balances · holds"]
        led["<b>payflow-ledger</b><br/>:8087 · gRPC :50053<br/>double-entry ledger"]
    end

    subgraph async["Async (AP)"]
        k{{"Kafka<br/>payment · account · ledger<br/>· notification .events"}}
        notif["<b>payflow-notification</b><br/>:8082<br/>idempotent consumer"]
        rec["<b>payflow-reconciler</b><br/>:8083<br/>invariant auditor"]
    end

    pg[("PostgreSQL 16")]
    rd[("Redis 7")]

    client -- HTTPS --> gw
    gw -- gRPC --> pay & acc & led
    pay -- "HoldFunds / ReleaseFunds<br/>DebitAccount / ReverseDebit<br/>CreditAccount / ReverseCredit" --> acc
    pay -- "PostTransaction<br/>ReverseTransaction" --> led
    gw -. "token bucket · idempotency cache" .-> rd
    pay & acc & led -- "state + outbox row<br/>(same transaction)" --> pg
    pg -- "outbox poller<br/>SKIP LOCKED" --> k
    k --> notif
    rec -- "audit queries" --> pg

    classDef svc fill:#0f172a,stroke:#38bdf8,color:#e2e8f0
    classDef store fill:#111827,stroke:#a78bfa,color:#e9d5ff
    class gw,pay,acc,led,notif,rec svc
    class pg,rd,k store
```

### Inside every service: ports and adapters

The domain never imports Spring Web, gRPC or JPA. Adapters depend on the domain, never the other way round, so each core is unit-testable without a container.

```mermaid
flowchart LR
    subgraph in["Inbound adapters"]
        grpcIn["gRPC service<br/><code>PaymentGrpcService</code>"]
        rest["REST controller<br/>(gateway)"]
        sched["@Scheduled jobs<br/><code>SagaRecoveryJob</code>"]
    end
    subgraph app["Use cases"]
        uc["<code>PaymentService</code> · <code>SagaOrchestrator</code><br/><code>SagaRecoveryService</code>"]
    end
    subgraph dom["Domain (pure Java)"]
        d["<code>Payment</code> · <code>SagaStep</code> · <code>PaymentStatus</code><br/><code>LedgerTransaction</code> · <code>DoubleEntryFactory</code> · <code>Hold</code>"]
    end
    subgraph ports["Outbound ports (interfaces)"]
        p1["<code>PaymentRepository</code>"]
        p2["<code>AccountServicePort</code>"]
        p3["<code>LedgerServicePort</code>"]
    end
    subgraph out["Outbound adapters"]
        jpa["JPA / Postgres"]
        gcli["gRPC clients<br/>+ CircuitBreaker + Retry"]
        ob["<code>OutboxWriter</code>"]
    end
    in --> app --> dom
    app --> ports
    jpa -. implements .-> p1
    gcli -. implements .-> p2 & p3
    app --> ob
```

### Repository layout

```
PayFlow/
├── payflow-common/        shared outbox, idempotency, Kafka + DLQ, error model, observability, gRPC stubs
├── payflow-gateway/       REST edge: JWT security, rate-limit filter, idempotency filter, admin DLQ API
├── payflow-payment/       saga orchestrator, payment state machine, recovery job, gRPC server
├── payflow-account/       accounts, two-phase holds, pessimistic locking, gRPC server
├── payflow-ledger/        append-only double-entry ledger, point-in-time balances, gRPC server
├── payflow-notification/  Kafka consumer for payment events
├── payflow-reconciler/    scheduled cross-service audit + on-demand REST trigger
├── proto/                 account · ledger · payment .proto contracts (v1)
├── migrations/            Flyway SQL per bounded context
├── deployments/           Dockerfiles + Grafana provisioning (datasource, dashboard, alerts)
├── configs/               Prometheus scrape config + alert rules
└── .github/workflows/     CI: compile → unit → integration/E2E → package + docker build
```

---

## 🔄 The payment saga

A single 2PC transaction across three databases would block on the slowest participant and fail with it. PayFlow uses an **orchestrated saga** instead. Every step is persisted in `saga_steps` before and after it runs, so a crash at any point can be resumed or rolled back.

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant G as Gateway
    participant P as Payment (orchestrator)
    participant A as Account
    participant L as Ledger
    participant DB as Postgres (payment + outbox)
    participant K as Kafka

    C->>G: POST /api/v1/payments + Idempotency-Key
    G->>G: verify JWT · token bucket · SHA-256 body fingerprint
    G->>P: gRPC CreatePayment
    P->>DB: INSERT payment (CREATED) — UNIQUE idempotency_key
    Note over P: VALIDATE
    P->>A: HoldFunds(source, amount)
    A->>A: SELECT … FOR UPDATE<br/>available = balance − Σ active holds
    A-->>P: hold ACTIVE
    P->>A: DebitAccount (capture hold on source)
    P->>A: CreditAccount (destination) — idempotent per payment
    P->>L: PostTransaction(debit −x, credit +x)
    L->>L: assert Σ amounts = 0
    L-->>P: POSTED
    P->>DB: status COMPLETED + payment.completed event<br/>(one transaction)
    P-->>G: COMPLETED
    G-->>C: 201 Created
    DB-->>K: each service's outbox poller publishes its own events<br/>(payment.events · account.events · ledger.events)

    rect rgba(248,113,113,0.12)
    Note over P,L: Any step fails or times out → compensate completed steps in reverse
    P->>L: ReverseTransaction (counter-entries, never deletes)
    P->>A: ReverseCredit (destination)
    P->>A: ReverseDebit / ReleaseFunds (source)
    P->>DB: FAILED → COMPENSATING → COMPENSATED<br/>+ payment.compensated event (one transaction)
    end
```

| # | Step | Forward action | Compensation (run in reverse order) |
|:-:|:---|:---|:---|
| 1 | `VALIDATE` | Amount > 0, distinct accounts, valid currency | none |
| 2 | `HOLD` | `HoldFunds` on the source, under a row lock | `ReleaseFunds` |
| 3 | `DEBIT` | `DebitAccount` captures the hold and debits the source | `ReverseDebit` |
| 4 | `CREDIT` | `CreditAccount` on the destination | `ReverseCredit` |
| 5 | `LEDGER` | `PostTransaction`: balanced debit and credit legs | `ReverseTransaction` (counter-entries) |
| 6 | `CONFIRM` | Mark `COMPLETED` and write `payment.completed` | none |

Only steps that **completed** are compensated. A step that failed never took effect, so there is nothing to undo.

### Payment state machine

Implemented with **Spring Statemachine**. Illegal transitions are rejected (`INVALID_TRANSITION`, HTTP 422 / gRPC `FAILED_PRECONDITION`), so a payment can never jump from `HOLDING` to `COMPLETED`. The single `CREDITING` state spans both the destination credit and the ledger post; the `LEDGER` step is the one that fires `CREDIT` and leaves it.

```mermaid
stateDiagram-v2
    direction LR
    [*] --> CREATED
    CREATED --> VALIDATING: VALIDATE
    VALIDATING --> HOLDING: PASS_VALIDATION
    HOLDING --> DEBITING: HOLD_FUNDS
    DEBITING --> CREDITING: DEBIT
    CREDITING --> CONFIRMING: CREDIT
    CONFIRMING --> COMPLETED: CONFIRM
    VALIDATING --> FAILED: FAIL
    HOLDING --> FAILED: FAIL
    DEBITING --> FAILED: FAIL
    CREDITING --> FAILED: FAIL
    CONFIRMING --> FAILED: FAIL
    FAILED --> COMPENSATING: START_COMPENSATION
    COMPENSATING --> COMPENSATED: COMPENSATED
    COMPLETED --> [*]
    COMPENSATED --> [*]
```

### Crash recovery without double execution

`SagaRecoveryJob` sweeps for payments stuck in a non-terminal state for more than 5 minutes. Several payment instances may run the job at once, so each worker must **claim a lease** first with an optimistic compare-and-swap:

```sql
UPDATE payments
   SET version = version + 1, updated_at = NOW()
 WHERE id = :id AND version = :version AND updated_at <= :cutoff;
-- 0 rows updated → another worker (or the live orchestrator) owns it → back off
```

Completed steps are skipped on resume (`StepStatus.COMPLETED`), and every call the saga makes is safe to replay, forward or compensating: the debit is a no-op once its hold is `CAPTURED`, the destination credit is recorded per payment in `payment_credits` (so it can apply once and reverse once), the source refund is recorded by moving the payment's hold from `CAPTURED` to `RELEASED` (so a retried `ReverseDebit` cannot refund twice, and a late retried debit is refused), and the ledger post is keyed by the payment's idempotency key. `ReverseCredit` refuses to push a balance negative: if the credited funds were already spent it fails loudly, the saga raises a `saga.compensation.failed` event, and the payment is flagged for manual follow-up instead of silently losing money.

---

## 📐 Correctness guarantees

### 1 · Double-entry ledger

$$\sum_{i=1}^{n} \text{amount}_i = 0 \qquad \text{amount}_i \in \mathbb{Z}\setminus\{0\}$$

`DoubleEntryFactory` builds the debit and credit legs together and refuses to emit an unbalanced set. The ledger is **append-only**: corrections are new counter-entries, never `UPDATE` or `DELETE`. Each entry stores `balance_after`, which allows **point-in-time balance queries** (`GetBalanceAtTime`).

### 2 · Two-phase holds

$$\text{available} = \text{balance} - \sum_{h \in \text{ACTIVE holds}} h.\text{amount}$$

A hold is reserved under a row lock and later `CAPTURED`, `RELEASED` or `EXPIRED`. Concurrent payments against the same hot account are serialised by Postgres, not by hope.

### 3 · Money is an integer

Every amount is a `BIGINT` in minor units (paise or cents) with `CHECK (amount > 0)` on payments and holds. No `double` touches money anywhere in the codebase.

### Data model

```mermaid
erDiagram
    ACCOUNTS ||--o{ HOLDS : "reserves"
    ACCOUNTS ||--o{ PAYMENT_CREDITS : "receives"
    PAYMENTS ||--|{ SAGA_STEPS : "orchestrates"
    PAYMENTS ||..o| LEDGER_TRANSACTIONS : "settles as"
    LEDGER_TRANSACTIONS ||--|{ LEDGER_ENTRIES : "Σ amount = 0"
    PAYMENTS ||..o{ OUTBOX_EVENTS : "emits"

    ACCOUNTS {
        uuid id PK
        uuid owner_id
        enum account_type "USER | MERCHANT | SYSTEM | ESCROW"
        bigint balance "minor units"
        enum status "ACTIVE | SUSPENDED | CLOSED"
        int version
    }
    HOLDS {
        uuid id PK
        uuid account_id FK
        uuid payment_id
        bigint amount "CHECK > 0"
        enum status "ACTIVE | CAPTURED | RELEASED | EXPIRED"
        timestamptz expires_at "partial index WHERE ACTIVE"
    }
    PAYMENT_CREDITS {
        uuid payment_id PK "one credit per payment"
        uuid account_id FK
        bigint amount "CHECK > 0"
        enum status "APPLIED | REVERSED"
    }
    PAYMENTS {
        uuid id PK
        varchar idempotency_key UK
        uuid source_account_id
        uuid dest_account_id
        bigint amount "CHECK > 0"
        enum status "10-state lifecycle"
        jsonb metadata
        int version "optimistic lock + recovery lease"
    }
    SAGA_STEPS {
        uuid payment_id FK
        enum step_name "VALIDATE | HOLD | DEBIT | CREDIT | LEDGER | CONFIRM"
        int step_order
        enum status "PENDING · EXECUTING · COMPLETED · FAILED · COMPENSATING · COMPENSATED"
        int version
    }
    LEDGER_TRANSACTIONS {
        uuid id PK
        uuid payment_id
        varchar idempotency_key UK
    }
    LEDGER_ENTRIES {
        bigserial id PK
        uuid transaction_id FK
        uuid account_id
        bigint amount "signed"
        bigint balance_after
    }
    OUTBOX_EVENTS {
        bigserial id PK
        varchar aggregate_id "Kafka partition key"
        varchar event_type
        jsonb payload
        timestamptz published_at "NULL = pending"
        int retry_count
    }
```

### Transactional outbox → Kafka

```mermaid
flowchart LR
    subgraph tx["One Postgres transaction"]
        s["business state change<br/>(e.g. debit an account)"]
        o["INSERT INTO outbox_events<br/>(published_at = NULL)"]
    end
    tx -- COMMIT --> poll
    poll["OutboxPoller (every 500 ms)<br/>SELECT … WHERE published_at IS NULL<br/><b>FOR UPDATE SKIP LOCKED</b>"]
    poll -- "key = aggregate id<br/>acks = all" --> kafka{{Kafka}}
    kafka --> c1["notification<br/>(idempotent)"]
    poll -- "SET published_at = NOW()<br/>(failures: retry_count + 1)" --> done[(outbox)]
    c1 -- "poison message after retries" --> dlq[("dead_letter_queue")]
    dlq -- "ROLE_ADMIN replay<br/>row-locked · reprocessed_by audited" --> kafka
```

- **No dual write.** The event exists if and only if the state change committed.
- **Horizontally safe.** `SKIP LOCKED` lets N pollers split the backlog without coordination.
- **Ordered per aggregate.** Partition key = aggregate id, so one payment's events stay in FIFO order.
- **At-least-once, on purpose.** A crash between publish and setting `published_at` re-sends the event. Consumers deduplicate, which is cheaper and more available than XA between Postgres and Kafka.

Every service writes its own outbox rows, and the poller routes them to `<aggregate>.events`:

| Topic | Events |
|:---|:---|
| `payment.events` | `saga.start` · `payment.completed` · `payment.compensated` · `saga.compensation.failed` |
| `account.events` | `AccountCreated` · `FundsHeld` · `FundsReleased` · `AccountDebited` · `DebitReversed` · `AccountCredited` · `CreditReversed` |
| `ledger.events` | `LedgerTransactionPosted` · `LedgerTransactionReversed` |

The terminal payment events are written in the **same transaction** as the status change, so a consumer never sees `payment.completed` for a payment that rolled back.

### Continuous reconciliation

`payflow-reconciler` runs a keyset-paginated audit across payments, ledger transactions and outbox rows. It classifies every discrepancy:

| Category | Mismatch types |
|:---|:---|
| Missing | `MISSING_LEDGER_TRANSACTION` · `EMPTY_LEDGER_ENTRIES` · `MISSING_OUTBOX_EVENT` |
| Duplicated | `DUPLICATE_LEDGER_TRANSACTION` |
| Unbalanced | `UNBALANCED_LEDGER_ENTRIES` · `DEBIT_AMOUNT_MISMATCH` · `CREDIT_AMOUNT_MISMATCH` |

Trigger a run with `POST :8083/api/v1/reconciliation/run` and read results at `GET :8083/api/v1/reconciliation/last-report`.

---

## 🛡 Edge security

Every request passes through three filters at the gateway before any money moves.

```mermaid
flowchart LR
    r([request]) --> ip{"remote addr in<br/>trusted proxies?"}
    ip -- no --> sock["client IP = socket address<br/>(X-Forwarded-For ignored)"]
    ip -- yes --> xff["walk X-Forwarded-For<br/>right → left past trusted hops"]
    sock & xff --> tb["Redis Lua token bucket<br/>atomic refill + take"]
    tb -- empty --> r429["429 + Retry-After"]
    tb -- "Redis down" --> local["bounded in-memory bucket<br/>X-RateLimit-Fallback: local"]
    tb -- ok --> jwt{"JWT valid?<br/>sig · exp · iss · aud · role"}
    local --> jwt
    jwt -- no --> r401["401"]
    jwt -- yes --> idem{"Idempotency-Key"}
    idem -- "seen, same SHA-256" --> replay["replay cached response"]
    idem -- "seen, different body" --> r409["409 IDEMPOTENCY_CONFLICT"]
    idem -- "in flight" --> r409b["409 in progress"]
    idem -- new --> go["→ downstream gRPC"]
```

| Control | Detail |
|:---|:---|
| **JWT** | HMAC-SHA256; requires `iss = payflow-gateway`, `aud ∋ payflow-services`; role must be one of `ROLE_USER` · `ROLE_ADMIN` · `ROLE_SERVICE`. Missing, blank or unknown roles → 401 |
| **Secret hygiene** | Startup fails if the secret is shorter than 32 bytes, or if a dev secret is used under `prod`, `production` or `staging` profiles |
| **RBAC** | `/admin/**` requires `ROLE_ADMIN` |
| **Rate limiting** | Continuous token bucket in one Lua script (no fixed-window 2× burst). Emits `X-RateLimit-Limit` and `X-RateLimit-Remaining` headers |
| **Idempotency scope** | Keys are scoped `{principal}:{method}:{uri}:{key}`, so one tenant cannot replay another's response. 2xx and 4xx responses are cached; 5xx never is, so clients can retry. Bodies over 64 KB skip the cache |
| **Ground truth** | Redis only accelerates. `UNIQUE (idempotency_key)` in Postgres makes duplicates impossible even if Redis is wiped |
| **Containers** | Images run as an unprivileged `payflow` user |

---

## ⚡ Benchmarks

Measured with **OpenJDK JMH 1.37** on JDK 21 (Apple M4, single thread, 1 fork, 2×1 s warm-up, 3×1 s measurement). These isolate the CPU cost of the domain core. Network, disk and lock time are excluded on purpose.

<p align="center"><img src="docs/assets/jmh-run.svg" alt="JMH benchmark output" width="92%"></p>

| Operation | Avg latency | Throughput (1 thread) | What it measures |
|:---|---:|---:|:---|
| Double-entry construction + Σ = 0 check | **54 ns** | **18.8 M ops/s** | `DoubleEntryFactory` debit/credit legs + invariant |
| Saga pipeline (domain only) | **79 ns** | **12.6 M ops/s** | `Payment` through all 6 forward states to `COMPLETED` |
| Idempotency key + SHA-256 digest | **176 ns** | **5.6 M ops/s** | Entity creation + payload fingerprint |
| Full Spring Statemachine graph | **88 µs** | **11 K ops/s** | Building and driving a real `StateMachine` instance |

**Takeaway:** the in-process domain work costs nanoseconds, so end-to-end latency is decided by gRPC hops, Postgres row locks and Kafka acks. The one heavyweight piece is building a Spring Statemachine per payment (~88 µs). Caching or pooling machine instances is the obvious next optimisation. Methodology is in [docs/BENCHMARK.md](docs/BENCHMARK.md).

Reproduce:

```bash
mvn -pl payflow-payment -am test-compile
```

```bash
cd payflow-payment && mvn dependency:build-classpath -Dmdep.outputFile=cp.txt -Dmdep.includeScope=test && java -cp "target/test-classes:target/classes:$(cat cp.txt)" org.openjdk.jmh.Main PaymentBenchmark -f 1 -wi 2 -i 3 -bm thrpt,avgt -tu us
```

---

## 🧪 Testing

**67 test classes and 438 `@Test` methods** across unit, slice, Postgres integration, gRPC in-process, concurrency/chaos and end-to-end suites.

<p align="center"><img src="docs/assets/test-run.svg" alt="Test run output" width="96%"></p>

```mermaid
flowchart BT
    u["<b>Unit</b><br/>domain invariants · state machine matrix · token bucket · JWT claims"]
    s["<b>Slice / component</b><br/>controllers (MockMvc) · gRPC services · repositories · Flyway migrations"]
    i["<b>Integration</b> (*IT)<br/>real gRPC servers · Postgres repositories"]
    e["<b>E2E + chaos</b> (*E2ETest)<br/>full saga · compensation · concurrent overdraft attempts"]
    u --> s --> i --> e
```

Highlights:

- **`StateMachineReconstructionTest`**: 46 tests covering every state, every transition permutation, and rebuilding a machine from persisted state.
- **`PaymentConcurrencyAndChaosE2ETest`**: fires competing payments at the same account and asserts zero overdrafts and no deadlocks.
- **`PaymentCompensationE2ETest`**: injects a ledger failure mid-saga and asserts holds are released and balances restored.
- **`GrpcClientsResilienceTest`**: circuit breaker and retry behaviour on downstream gRPC failures.
- **`DoubleEntryFactoryTest$InvariantTests`**: unbalanced, zero-amount and single-legged inputs are all rejected.
- **`ReconciliationServiceTest`**: seeded anomalies are classified into the right mismatch type.

CI ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs four stages: **compile + proto gen + compose validation → unit → integration/E2E → package JARs + build images**.

---

## 🚀 Quick start

**Requirements:** JDK 21, Maven 3.9+, Docker.

```bash
git clone https://github.com/omgond7/PayFlow.git && cd PayFlow
```

```bash
cp .env.example .env && sed -i.bak "s/^PAYFLOW_JWT_SECRET=.*/PAYFLOW_JWT_SECRET=$(openssl rand -hex 32)/" .env
```

```bash
make docker-up
```

```bash
make kafka-topics && make seed
```

```bash
make test-all
```

Run `make help` for every target, including `run-<service>` to start a single service locally against the Docker infrastructure.

### Service and port map

| Component | HTTP | gRPC | Role |
|:---|:---:|:---:|:---|
| `payflow-gateway` | 8080 (mgmt 8081) | — | REST edge, auth, rate limit, idempotency, admin DLQ |
| `payflow-payment` | 8085 | 50051 | Saga orchestrator, state machine, recovery |
| `payflow-account` | 8086 | 50052 | Accounts, holds, row locks |
| `payflow-ledger` | 8087 | 50053 | Double-entry ledger, point-in-time balance |
| `payflow-notification` | 8082 | — | Kafka consumer |
| `payflow-reconciler` | 8083 | — | Scheduled and on-demand audits |
| PostgreSQL / Redis / Kafka | 5432 / 6379 / 9092 | — | State, cache, events |
| Jaeger / Prometheus / Grafana | 16686 / 9090 / 3000 | — | Traces, metrics, dashboards |

---

## 🎮 API tour

```bash
# 1. Get a token (dev endpoint)
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice","role":"ROLE_USER"}' | jq -r .token)

# 2. Open two accounts (amounts are minor units: 100000 = ₹1,000.00)
curl -s -X POST localhost:8080/api/v1/accounts -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"ownerId":"6f1c2a9e-1b7d-4c3a-9a51-2d8e4f0b7a11","accountType":"USER","currency":"INR","initialBalance":100000}'

# 3. Pay, safely retryable
curl -s -X POST localhost:8080/api/v1/payments -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" -H 'Content-Type: application/json' \
  -d '{"sourceAccountId":"<src>","destAccountId":"<dst>","amount":25000,"currency":"INR","description":"Invoice #8921"}'

# 4. Inspect the ledger and a historical balance
curl -s "localhost:8080/api/v1/ledger/<src>/entries?limit=10" -H "Authorization: Bearer $TOKEN"
curl -s "localhost:8080/api/v1/ledger/<src>/balance-at?at=2026-10-20T12:00:00Z" -H "Authorization: Bearer $TOKEN"

# 5. Operate the dead-letter queue (ROLE_ADMIN)
curl -s "localhost:8080/admin/dlq?limit=20&unprocessedOnly=true" -H "Authorization: Bearer $ADMIN_TOKEN"
curl -s -X POST localhost:8080/admin/dlq/1/reprocess -H "Authorization: Bearer $ADMIN_TOKEN"
```

<details>
<summary><b>gRPC contracts</b> (<code>proto/*/v1</code>)</summary>

| Service | RPCs |
|:---|:---|
| `PaymentService` | `CreatePayment` · `GetPayment` |
| `AccountService` | `CreateAccount` · `GetAccount` · `HoldFunds` · `ReleaseFunds` · `DebitAccount` · `ReverseDebit` · `CreditAccount` · `ReverseCredit` |
| `LedgerService` | `PostTransaction` · `ReverseTransaction` · `GetEntries` · `GetBalanceAtTime` |

</details>

<details>
<summary><b>Error model</b>: one code, two transports</summary>

| `ErrorCode` | HTTP | gRPC |
|:---|:---:|:---|
| `VALIDATION_ERROR` | 400 | `INVALID_ARGUMENT` |
| `UNAUTHORIZED` | 401 | `UNAUTHENTICATED` |
| `NOT_FOUND` | 404 | `NOT_FOUND` |
| `CONFLICT` | 409 | `ALREADY_EXISTS` |
| `INSUFFICIENT_FUNDS` | 422 | `FAILED_PRECONDITION` |
| `INVALID_TRANSITION` | 422 | `FAILED_PRECONDITION` |
| `INTERNAL_ERROR` | 500 | `INTERNAL` |

</details>

---

## 📊 Observability

- **Tracing:** OpenTelemetry OTLP exporter → Jaeger. Context propagates across gRPC calls and Kafka headers.
- **Metrics:** Micrometer at `/actuator/prometheus`, scraped by Prometheus, with alert rules in [`configs/alert_rules.yml`](configs/alert_rules.yml).
- **Dashboard:** [`payflow-overview.json`](deployments/grafana/provisioning/dashboards/payflow-overview.json) is auto-provisioned into Grafana with 9 panels in three rows:

| Business & transactions | Reconciliation & recovery | Runtime health |
|:---|:---|:---|
| Payment rate (TPS) | Reconciliation discrepancies & audit runs | JVM memory & ZGC |
| Latency p50 / p95 / p99 | DLQ backlog & replays | HikariCP pool & waiting threads |
| Active sagas & per-step latency | Stuck-saga recovery & compensation sweeps | |
| Ledger ingestion rate | | |

- **Logs:** structured JSON with trace and span IDs, ready for ELK or OpenSearch.
- **Health:** custom indicators for Postgres, Redis and Kafka, plus liveness and readiness probes.

---

## 🧭 Engineering decisions

<details open>
<summary><b>Saga orchestration over choreography</b></summary>

With choreography the flow of a payment is spread across event handlers in four services. Orchestration puts it in one place (`SagaOrchestrator`), with a persisted step log. That makes "where is payment X and what has to be undone?" a single query, which matters more than decoupling when money is involved.
</details>

<details>
<summary><b>CP for money, AP for everything else</b></summary>

Accounts, payments and the ledger reject writes rather than risk inconsistency: row locks, optimistic versions and ACID transactions. Notifications and analytics accept eventual consistency through Kafka. Mixing the two models deliberately keeps the strict parts small.
</details>

<details>
<summary><b>Schema per service, one Postgres instance</b></summary>

Account, ledger and payment each own a Postgres schema (`account`, `ledger`, `payment`), with their own Flyway history table and migrations under `db/migration/<service>`. No service can see or migrate another's tables. The reconciler is the single deliberate exception: a read-only auditor with `search_path = payment, ledger`. One instance keeps local development cheap, and moving a schema to its own database later is a connection-string change.
</details>

<details>
<summary><b>Pessimistic locks on balances, optimistic locks on payments</b></summary>

Balances on hot accounts are highly contended, so retry storms under optimistic locking would be worse than queueing on a row lock. Payment rows are rarely contended (one orchestrator per payment), so a `version` column is cheaper. That same column also serves as the recovery lease.
</details>

<details>
<summary><b>At-least-once and idempotency, instead of exactly-once</b></summary>

Exactly-once across Postgres and Kafka would need XA or Kafka transactions coupled to the DB, which costs latency and availability. At-least-once delivery with idempotent consumers and DB uniqueness constraints gives the same observable result with fewer moving parts.
</details>

<details>
<summary><b>Redis is an accelerator, never the source of truth</b></summary>

Rate limiting fails open to a bounded local bucket and says so in a response header. Idempotency falls back to the Postgres unique constraint. Losing Redis degrades performance, not correctness.
</details>

<details>
<summary><b>Virtual threads for saga execution</b></summary>

Saga steps spend almost all their time blocked on gRPC and JDBC. `Executors.newVirtualThreadPerTaskExecutor()` keeps the simple blocking code style while letting thousands of in-flight sagas run without sizing a thread pool.
</details>

---

## 🗺 Roadmap

- [ ] Reconcile account balances against ledger sums (the reconciler checks payments ↔ ledger ↔ outbox today, not account balances)
- [ ] Publish `payment.failed` separately from `payment.compensated` so consumers can tell a rejected payment from a rolled-back one
- [ ] Cache or pool Spring Statemachine instances (the 88 µs hot spot above)
- [ ] Testcontainers for the whole stack in CI
- [ ] Multi-currency payments with FX legs in the ledger
- [ ] Outgoing webhook delivery with signed payloads and exponential backoff
- [ ] k6 load test for end-to-end TPS and latency figures

---

<p align="center">
  <sub>Built by <a href="https://github.com/omgond7">Om Gond</a> · Java 21 · Spring Boot · gRPC · Kafka · PostgreSQL · Redis</sub>
</p>
