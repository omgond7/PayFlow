# PayFlow Architecture & System Design Document

This document provides the exhaustive architectural, theoretical, and operational design of the **PayFlow Distributed Payment Processing Engine**.

---

## 1. Architectural Principles & Hexagonal Design

PayFlow follows **Hexagonal Architecture (Ports & Adapters)** to decouple business domain invariants from infrastructure concerns:

```
                      ┌─────────────────────────────────────────┐
                      │             INBOUND ADAPTERS            │
                      │  - Spring Web REST Controllers          │
                      │  - gRPC Service Implementations         │
                      │  - Kafka Consumer Listeners             │
                      └───────────────────┬─────────────────────┘
                                          │
                                          ▼
                      ┌─────────────────────────────────────────┐
                      │              INBOUND PORTS              │
                      │  - PaymentUseCase / CreatePaymentPort   │
                      │  - AccountUseCase / ReserveHoldPort     │
                      │  - LedgerUseCase / RecordTransactionPort│
                      └───────────────────┬─────────────────────┘
                                          │
                                          ▼
                      ┌─────────────────────────────────────────┐
                      │               CORE DOMAIN               │
                      │  - Entities: Payment, Account, Hold,    │
                      │              LedgerEntry, OutboxEvent   │
                      │  - Invariants: Non-negative balance,    │
                      │    Double-entry sum == 0, Valid state   │
                      │  - State Machines & Domain Events       │
                      └───────────────────┬─────────────────────┘
                                          │
                                          ▼
                      ┌─────────────────────────────────────────┐
                      │             OUTBOUND PORTS              │
                      │  - PaymentRepository                    │
                      │  - AccountRepository / LockPort         │
                      │  - LedgerRepository                     │
                      │  - OutboxWriter / EventPublisherPort    │
                      └───────────────────┬─────────────────────┘
                                          │
                                          ▼
                      ┌─────────────────────────────────────────┐
                      │            OUTBOUND ADAPTERS            │
                      │  - Spring Data JPA / Hibernate (Postgres)│
                      │  - Redisson / Redis Distributed Lock    │
                      │  - Spring Kafka Event Dispatcher        │
                      └─────────────────────────────────────────┘
```

---

## 2. CAP Theorem Positioning & Trade-Offs

Distributed financial systems must make deliberate trade-offs between **Consistency (C)**, **Availability (A)**, and **Partition Tolerance (P)**.

```
                  Consistency (C)
                     ▲
                    / \
                   /   \
                  /  ★  \  <-- PayFlow Core (CP)
                 /       \     [Payments, Accounts, Ledger]
                /         \
Availability (A) ────────── Partition Tolerance (P)
                    ▲
                    │
           PayFlow Notifications & Telemetry (AP)
```

### 2.1 Core Ledger & Account Subsystems: CP (Consistency + Partition Tolerance)
- **Why**: In financial ledgers, double-spending or money creation from thin air is an unacceptable fatal violation. We prioritize **linearizability and strict consistency** over 100% availability.
- **Mechanism**:
  - Pessimistic Row Locking (`SELECT ... FOR UPDATE`) during fund reservation.
  - Relational ACID transactions across accounts and ledger entries.
  - Optimistic versioning (`@Version`) on Payment entity to reject concurrent conflicting state transitions.
  - If a network partition isolates a database node from the consensus group, writes are rejected rather than risking inconsistent reads/writes.

### 2.2 Notification & Reporting Subsystems: AP (Availability + Partition Tolerance)
- **Why**: Delivery of customer email/SMS notifications and asynchronous audit ingestion can tolerate small propagation delays without affecting fund balance integrity.
- **Mechanism**:
  - Asynchronous event delivery via Kafka with **At-Least-Once Delivery**.
  - Eventual consistency: Notification service buffers messages during downstream outages and retries automatically.
  - Consumers enforce **Idempotency Keys** to prevent duplicate messages from causing repeated external actions.

---

## 3. Kafka Partitioning & Message Ordering Strategy

In payment processing, processing events for a single account or payment out of order could cause invalid balance calculations (e.g. processing a debit before the corresponding credit).

```
   Payment Event Stream (Kafka Topic: payment.events)
  ┌─────────────────────────────────────────────────────────────┐
  │ Key: source_account_id = "acc-alice-123"                    │
  │ Hash(Key) % Partitions -> Assigned to Partition 2           │
  └──────────────────────────────┬──────────────────────────────┘
                                 │
                                 ▼
                     ┌───────────────────────┐
                     │      Partition 2      │
                     │ ┌───────────────────┐ │
                     │ │ Event 1: HoldReq  │ │ (Offset 101)
                     │ ├───────────────────┤ │
                     │ │ Event 2: HoldRes  │ │ (Offset 102)
                     │ ├───────────────────┤ │
                     │ │ Event 3: Captured │ │ (Offset 103)
                     │ ├───────────────────┤ │
                     │ │ Event 4: Complete │ │ (Offset 104)
                     │ └───────────────────┘ │
                     └───────────────────────┘
                                 │
                                 ▼ (Strict FIFO Consumption)
                     ┌───────────────────────┐
                     │   Notification /      │
                     │   Reconciler Worker   │
                     └───────────────────────┘
```

### Partition Key Invariants
1. **Account Lifecycle Events**: Keyed by `source_account_id` or `dest_account_id`. Guarantees all balance mutations for an account land on the **same Kafka partition**, ensuring strict single-thread FIFO sequencing.
2. **Payment Saga Events**: Keyed by `payment_id`. Guarantees all lifecycle transitions for a specific payment (`CREATED` -> `VALIDATING` -> `HOLDING` -> `DEBITING` -> `CREDITING` -> `CONFIRMING` -> `COMPLETED`) are consumed in strict chronological order.
3. **Consumer Rebalance Handling**:
   - `enable.auto.commit: false`
   - Offsets are committed only after the consumer successfully processes the event and executes any idempotent side effects.

---

## 4. Saga Orchestrator & State Machine Model

PayFlow uses **Orchestration-Based Saga** to maintain data consistency across decoupled microservices without distributed 2PC (Two-Phase Commit) locks.

### 4.1 Forward Execution Lifecycle

The payment moves through the `PaymentStatus` states below while the orchestrator runs six persisted steps (`saga_steps`). Each step is skipped on resume if it already `COMPLETED`.

```
Client Request
      │
      ▼
  [CREATED] ──── Step 1 VALIDATE ───────────────────────────────┐
      ▼                                                         │
 [VALIDATING]                                                   │
      ▼                                                         │
  [HOLDING]  ──── Step 2 HOLD    (AccountService.HoldFunds)     │
      ▼                                                         │
 [DEBITING]  ──── Step 3 DEBIT   (AccountService.DebitAccount)  │ any step
      ▼                                                         │ fails or
 [CREDITING] ──── Step 4 CREDIT  (AccountService.CreditAccount) │ times out
      │     └──── Step 5 LEDGER  (LedgerService.PostTransaction)│
      ▼                                                         │
 [CONFIRMING] ─── Step 6 CONFIRM ── writes payment.completed    │
      ▼                                                         │
 [COMPLETED]                                                    ▼
                                                           [FAILED]
                                                               ▼
                                                        [COMPENSATING]
                                                               ▼
                                                        [COMPENSATED] ── writes payment.compensated
```

`CREDITING` is one state that covers both the destination credit (step 4) and the ledger post (step 5): step 4 fires no state machine event, and step 5 fires `CREDIT` to leave the state.

### 4.2 Compensation

Only steps that **completed** are undone, in reverse order. A step that failed never took effect.

| Step | Compensation | Idempotent? |
|:---|:---|:---|
| 5 `LEDGER` | `ReverseTransaction` posts counter-entries (the ledger is append-only) | Yes, keyed by the payment's idempotency key |
| 4 `CREDIT` | `ReverseCredit` takes the credited amount back from the destination | Yes: `payment_credits` holds one row per payment (`APPLIED` → `REVERSED`), and a second reversal is a no-op |
| 3 `DEBIT` | `ReverseDebit` refunds the amount of the payment's `CAPTURED` hold, then moves the hold to `RELEASED` | Yes: the released hold is the record of the refund, so a retry is a no-op |
| 2 `HOLD` | `ReleaseFunds` | Yes: with no active hold it returns without changing anything |

`ReverseDebit` defines "what was debited" as the payment's `CAPTURED` hold. A `RELEASED` hold means the refund already happened (or the hold was released before any debit), and an `ACTIVE` hold means nothing was debited yet; both are no-ops, because crediting an undebited account would create money. The account row is locked first, so concurrent retries serialise and only one performs the refund. To keep a late retry of the *forward* debit from taking the refunded money again, `DebitAccount` refuses a payment whose hold is already `RELEASED`.

`CreditAccount` is idempotent for a similar reason: a retry, or a recovery run after a crash, finds the `payment_credits` row and returns without crediting again. A credit that was already reversed is rejected with `CONFLICT`, so a compensated payment cannot be re-applied. `ReverseCredit` refuses to take a balance below zero: if the credited funds were already spent, the compensation fails, the saga emits a `saga.compensation.failed` event, and the payment is flagged for manual follow-up.

### 4.3 Terminal Events

`payment.completed` and `payment.compensated` are inserted into `outbox_events` in the **same database transaction** as the payment's terminal status update, so the event exists if and only if that status change committed.

### 4.4 Automated Crash Resilience & Stranded Saga Sweeper
- **`SagaRecoveryService`**: Runs a background scheduled sweeper scanning for payments stuck in non-terminal states (`CREATED`, `VALIDATING`, `HOLDING`, `DEBITING`, `CREDITING`, `CONFIRMING`, `FAILED`, `COMPENSATING`) past a configurable timeout threshold (default 5 minutes).
- Each worker first claims the payment with an optimistic `version` compare-and-swap, so two workers never process the same payment.
- Automatically resumes forward execution or executes backward compensation.
- **Exponential Backoff Compensation**: Up to 3 retry attempts with exponential delay. On terminal failure, emits a critical DLQ event (`saga.compensation.failed`) for operator intervention.

---

## 5. Double-Entry Accounting Invariant

Every financial transaction in PayFlow must obey the fundamental equation of double-entry bookkeeping:

$$\sum_{i=1}^{n} \text{Debit}_i + \sum_{j=1}^{m} \text{Credit}_j = 0$$

### Ledger Rules:
1. **Append-Only Immutability**: Ledger entry rows are never updated or deleted. Corrections are made strictly by posting new offsetting reversal entries.
2. **Atomic Transaction Boundary**: A `LedgerTransaction` containing both Debit and Credit `LedgerEntries` is written within a single ACID database transaction.
3. **Continuous Reconciliation**: `payflow-reconciler` continuously audits all completed payments against the ledger, detecting:
   - Missing ledger transactions
   - Unbalanced debit/credit sums ($\ne 0$)
   - Credit amount mismatches
   - Missing outbox domain events

---

## 6. Failure Mode Matrix & Resilience Strategies

| # | Failure Scenario | Detection Mechanism | System Impact | Mitigation & Recovery Strategy | Consistency Guarantee |
| :- | :--- | :--- | :--- | :--- | :--- |
| **1** | **Client submits duplicate payment request** | `Idempotency-Key` filter + Redis distributed lock | No impact; prevents duplicate debit | Redis atomic `SETNX` lock + database unique idempotency record returns cached result. | Strict Linearizability |
| **2** | **Network drop during gRPC call to Ledger** | `CompletableFuture` / gRPC Deadline (3s) | Forward step fails | Orchestrator catches timeout, triggers Saga rollback compensation (releases account hold). | Eventual Consistency (Clean abort) |
| **3** | **Orchestrator node crashes mid-saga** | Payment in transient state past lease timeout | Processing paused | `SagaRecoveryService` detects stranded payments, acquires lock, and drives to completion or compensation. | Crash-resilient Eventual Consistency |
| **4** | **Database optimistic lock conflict** | `OptimisticLockingFailureException` | Transaction conflict on concurrent update | Automatic retry with refreshed entity version token. | Serializable |
| **5** | **Kafka broker temporary outage** | Kafka producer buffer timeout / Actuator | Event delivery delayed | Outbox events remain in PostgreSQL `outbox_events` table; polling worker resumes on broker reconnection. | Zero data loss (At-Least-Once) |
| **6** | **Compensation step fails (e.g. downstream service down)** | Retry loop exhaust in `compensate()` | Rollback stalled | Retried 3 times with exponential backoff; if still failing, routed to `dead_letter_queue` with critical alert. | Operator Assisted Eventual Consistency |
| **7** | **Redis cache / lock node restart** | Redisson connection health check | Temporary lock degradation | Fallback to PostgreSQL database unique constraint (`idempotency_key`, `version`). | Strong Safety |
| **8** | **High traffic burst / DDoS** | Gateway Redis Token Bucket rate limiter | Gateway overload | Returns HTTP 429 Too Many Requests; protects downstream gRPC services from thread starvation. | System Availability Maintained |
| **9** | **Ledger double-entry invariant imbalance** | `payflow-reconciler` automated audit | Silent data corruption prevented | Flags discrepancy with error type `UNBALANCED_LEDGER_ENTRIES`, increments Prometheus alert counter. | Immediate Detection & Audit Trail |
| **10**| **Outbox polling worker crash** | `SELECT ... FOR UPDATE SKIP LOCKED` | Poller process restart | Another worker instance immediately picks up unprocessed events without locking or blocking. | High-Availability Event Streaming |

---

## 7. Observability & Telemetry Architecture

```
 Microservices (Loom Threads)
  ├─> OpenTelemetry Tracing ─────────> OTLP (gRPC 4317) ──> Jaeger (Port 16686)
  ├─> Micrometer Prometheus Metrics ──> /actuator/prometheus ──> Prometheus (9090) ──> Grafana (3000)
  └─> Structured JSON Logs ──────────> Logstash Encoder ───> Console / FluentBit
```

### Telemetry Standards:
- **Distributed Trace Propagation**: `traceparent` W3C headers injected across HTTP gateway requests and gRPC metadata channels.
- **Golden Signals**:
  - **Latency**: P50, P95, P99 tracked via `payflow_request_duration_seconds`.
  - **Traffic**: Request rates via `payflow_request_total`.
  - **Errors**: Non-2xx/gRPC non-OK codes tagged by status.
  - **Saturation**: JVM heap utilization, Generational ZGC pause durations, and HikariCP connection pool saturation.
