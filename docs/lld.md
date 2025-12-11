# Cohort Engine — Low-Level Design

Reference: [High-Level Design](./hld.md)

---

## 1. Introduction

This document specifies the implementation details for the Cohort Engine — a real-time user segmentation platform that groups users into cohorts based on behavioral rules evaluated against live event streams.

**Scope:** Implementation contracts for each component, data schemas, API specifications, and operational runbooks.

**Reading Guide:**
- Event Contract → how source events must be structured
- Rule Engine → the DSL and how it translates to Flink SQL
- Component Implementation → each component's internals
- Data Layer → persistence schemas (PostgreSQL, Redis, Kafka)
- API Specification → REST contracts

---

## 2. Event Contract

Flink jobs consume events from Kafka topics registered in Schema Registry. This section defines the contract those events must satisfy.

### Required Fields

Every event type must include these base fields for cohort processing:

| Field | Type | Purpose |
|-------|------|---------|
| `event_id` | string | Deduplication key |
| `user_id` | string | Cohort grouping key |
| `event_time` | timestamp-millis | Windowing timestamp |

### Schema Example

```avro
{
  "type": "record",
  "name": "BillPaymentEvent",
  "namespace": "com.cred.events",
  "fields": [
    { "name": "event_id", "type": "string" },
    { "name": "user_id", "type": "string" },
    { "name": "event_time", "type": { "type": "long", "logicalType": "timestamp-millis" } },
    { "name": "amount", "type": { "type": "bytes", "logicalType": "decimal", "precision": 15, "scale": 2 } },
    { "name": "status", "type": "string" },
    { "name": "biller_id", "type": "string" }
  ]
}
```

### Field Discovery

Events Service exposes field metadata for rule validation:

```
GET /events/{event_type}/fields
→ [{ "name": "amount", "type": "DECIMAL" }, { "name": "status", "type": "STRING" }]
```

Type constraints: `sum/avg/min/max` require numeric fields; filters work on any type.

---

## 3. Rule Engine

Cohorts are defined as behavioral rules. When a user qualifies, they gain membership with an optional TTL that controls how long they remain in the cohort. This section specifies how rules are structured, validated, and translated to Flink SQL.

### 3.1 DSL Schema

```java
public record CohortDefinition(
    String name,
    String description,
    Rule rule,
    Integer ttlSeconds              // membership duration; null = permanent
) {}

public record Rule(
    Window window,
    List<EventGroup> groups,
    MatchType match                 // Default: ALL
) {}

public record Window(
    WindowType type,
    int size,
    TimeUnit unit,
    Integer slide                   // sliding only
) {}

public record EventGroup(
    String event,
    List<Filter> filter,
    List<Condition> having,
    MatchType match                 // Default: ALL
) {}

public record Filter(
    String field,
    FilterOp op,
    Object value
) {}

public record Condition(
    AggregateFunc fn,
    String field,                   // Required for SUM/AVG/MIN/MAX
    CompareOp op,
    double value
) {}

public enum MatchType { ALL, ANY }
public enum WindowType { TUMBLING, SLIDING, SESSION }
public enum TimeUnit { SECONDS, MINUTES, HOURS, DAYS }
public enum FilterOp { EQ, NEQ, GT, GTE, LT, LTE, IN, NOT_IN, IS_NULL, IS_NOT_NULL }
public enum AggregateFunc { COUNT, SUM, AVG, MIN, MAX }
public enum CompareOp { GTE, GT, EQ, LT, LTE }
```

### 3.2 Rule Examples

These examples demonstrate different rule patterns.

**Power Payers** — 3+ successful payments totaling ≥₹50K in 5 minutes

```json
{
  "name": "power-payers",
  "rule": {
    "window": { "type": "tumbling", "size": 5, "unit": "minutes" },
    "groups": [{
      "event": "bill_payment",
      "filter": [{ "field": "status", "op": "=", "value": "success" }],
      "having": [
        { "fn": "count", "op": ">=", "value": 3 },
        { "fn": "sum", "field": "amount", "op": ">=", "value": 50000 }
      ]
    }]
  },
  "ttlSeconds": 600
}
```

**VIP Candidates** — High frequency OR high value (either qualifies)

```json
{
  "name": "vip-candidates",
  "rule": {
    "window": { "type": "tumbling", "size": 1, "unit": "hours" },
    "groups": [{
      "event": "bill_payment",
      "filter": [{ "field": "status", "op": "=", "value": "success" }],
      "having": [
        { "fn": "count", "op": ">=", "value": 10 },
        { "fn": "sum", "field": "amount", "op": ">=", "value": 100000 }
      ],
      "match": "any"
    }]
  }
}
```

**Diwali Gamers** — Cross-event: spins AND scratches in same window

```json
{
  "name": "diwali-gamers",
  "rule": {
    "window": { "type": "tumbling", "size": 30, "unit": "minutes" },
    "groups": [
      {
        "event": "jackpot_spin",
        "filter": [{ "field": "jackpot_id", "op": "=", "value": "diwali_2024" }],
        "having": [{ "fn": "count", "op": ">=", "value": 3 }]
      },
      {
        "event": "scratch_card_reveal",
        "having": [{ "fn": "count", "op": ">=", "value": 5 }]
      }
    ]
  },
  "ttlSeconds": 1800
}
```

**Game Enthusiasts** — Cross-event OR: either game qualifies

```json
{
  "name": "game-enthusiasts",
  "rule": {
    "window": { "type": "tumbling", "size": 1, "unit": "hours" },
    "groups": [
      { "event": "jackpot_spin", "having": [{ "fn": "count", "op": ">=", "value": 5 }] },
      { "event": "scratch_card_reveal", "having": [{ "fn": "count", "op": ">=", "value": 10 }] }
    ],
    "match": "any"
  }
}
```

### 3.3 SQL Generation

Rules translate to Flink SQL based on group count and match semantics:

| Scenario | SQL Pattern |
|----------|-------------|
| Single group | `SELECT user_id ... GROUP BY user_id, TUMBLE(...) HAVING ...` |
| Single group, `match: "all"` | HAVING conditions joined with `AND` |
| Single group, `match: "any"` | HAVING conditions joined with `OR` |
| Multi-group, `match: "all"` | CTE per group → `INNER JOIN` on user_id + window_start |
| Multi-group, `match: "any"` | CTE per group → `FULL OUTER JOIN` + `WHERE NOT NULL` |

### 3.4 Validation

Validation occurs at cohort creation before job deployment:

| Check | Error Code |
|-------|------------|
| `name` matches `^[a-z0-9][a-z0-9-]{0,62}[a-z0-9]$` | `INVALID_NAME` |
| `window.type` valid | `INVALID_WINDOW_TYPE` |
| `window.size` > 0 | `INVALID_WINDOW_SIZE` |
| sliding requires `slide` ≤ `size` | `MISSING_SLIDE` / `SLIDE_EXCEEDS_WINDOW` |
| `groups` non-empty (1-10) | `EMPTY_GROUPS` |
| Event exists in Schema Registry | `UNKNOWN_EVENT` |
| `having` non-empty (1-5 per group) | `EMPTY_HAVING` |
| `field` required for sum/avg/min/max | `MISSING_FIELD` |
| Aggregate field is numeric | `TYPE_MISMATCH` |
| Filter fields exist in schema | `UNKNOWN_FIELD` |
| `ttlSeconds` in range 60-2592000 | `INVALID_TTL` |

---

## 4. Component Implementation

The system comprises components across Control, Processing, and Query layers. This section specifies implementation details for each, following the data flow from cohort creation through membership query.

### 4.1 Cohort Admin Service

Entry point for cohort management. Validates rules and coordinates job lifecycle.

| Aspect | Choice |
|--------|--------|
| Runtime | Java 17+ / Spring Boot 3.x |
| Persistence | PostgreSQL 15+ |

**Responsibilities:**
- Create, read, delete operations for cohort definitions (immutable once created)
- Rule validation with Schema Registry integration
- Job lifecycle commands (deploy, pause, resume, delete)

### 4.2 Job Orchestrator

Manages Flink job lifecycle via Kubernetes Operator. Triggered by Admin Service.

**State Machine:**

```
PENDING → DEPLOYING → RUNNING ⇄ PAUSED → DELETED
              ↓           ↓
           FAILED ←───────┘
```

**Resume Behavior:** Resumes from last committed offset, or earliest available event if offset is no longer available.

### 4.3 Flink Job

One job per cohort. Executes generated SQL and emits membership events.

| Aspect | Choice |
|--------|--------|
| State Backend | RocksDB |
| Checkpointing | 30s interval |
| Sink | Kafka membership topic |

**Startup sequence:**
1. Fetch cohort rule from Admin Service
2. Generate Flink SQL from rule definition
3. Register Kafka source tables
4. Execute continuous query
5. Emit membership events on window close

**Membership Event Schema:**

```json
{
  "userId": "user_123",
  "cohortId": "abc",
  "eventTimestamp": 1702200000000,
  "ttlSeconds": 600
}
```

### 4.4 Membership Consumer

Consumes membership events and updates Redis. Decoupled from Flink for durability.

**Write Logic:**

```
expiryScore = eventTimestamp + (ttlSeconds * 1000)  // Long.MAX_VALUE for permanent
ZADD user:{userId}:cohorts {expiryScore} {cohortId}
```

**Idempotency:** ZADD updates existing scores, so re-entry correctly resets TTL.

### 4.5 Query API

Serves membership lookups. Single Redis call per request.

| Endpoint | Description |
|----------|-------------|
| `GET /users/{userId}/cohorts` | All active cohorts for user |
| `GET /users/{userId}/cohorts/{cohortId}` | Single membership check |
| `POST /memberships/batch` | Batch check (max 100 users) |

### 4.6 End-to-End Flow

![Cohort Activation Sequence](./cohort-sequence-1.png)

---

## 5. Data Layer

### 5.1 PostgreSQL

Stores cohort definitions and job deployment state.

```sql
CREATE TABLE cohorts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(64) NOT NULL UNIQUE,
    description     TEXT,
    rule            JSONB NOT NULL,
    ttl_seconds     INTEGER,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ DEFAULT NOW(),
    created_by      VARCHAR(255) NOT NULL
);

CREATE TABLE job_deployments (
    id              UUID PRIMARY KEY,
    cohort_id       UUID REFERENCES cohorts(id) ON DELETE CASCADE,
    flink_job_id    VARCHAR(64),
    savepoint_path  TEXT,
    status          VARCHAR(32) NOT NULL,
    error_message   TEXT,
    created_at      TIMESTAMPTZ DEFAULT NOW()
);
```

### 5.2 Redis

Stores active memberships. ZSET enables efficient expiry filtering.

| Key | Type | Purpose |
|-----|------|---------|
| `user:{userId}:cohorts` | ZSET | Memberships (score = expiry timestamp) |

**Query pattern:**

```
ZRANGEBYSCORE user:{userId}:cohorts {now} +inf   // active memberships
```

### 5.3 Kafka Topics

| Topic | Partitions | Retention | Purpose |
|-------|------------|-----------|---------|
| `{event_type}` | Varies | — | Source events (external) |
| `cohort-engine.membership-changes` | 64 | 7 days | Membership events |
| `cohort-engine.dlq` | 8 | 14 days | Dead letters |

---

## 6. API Specification

### 6.1 Create Cohort

```http
POST /api/v1/cohorts
Content-Type: application/json

{
  "name": "power-payers",
  "description": "High value frequent payers",
  "rule": { ... },
  "ttlSeconds": 600
}

→ 201 { "id": "uuid", "name": "power-payers", "status": "PENDING", "createdAt": "..." }
```

### 6.2 Validation Error

```http
→ 400
{
  "error": "VALIDATION_FAILED",
  "details": [
    { "field": "rule.groups[0].having[1].field", "code": "MISSING_FIELD", "message": "Field required for sum aggregate" }
  ]
}
```

### 6.3 Lifecycle Operations

```http
POST /api/v1/cohorts/{id}/pause    → 202
POST /api/v1/cohorts/{id}/resume   → 202
DELETE /api/v1/cohorts/{id}        → 202  (terminates job, purges memberships)
```
