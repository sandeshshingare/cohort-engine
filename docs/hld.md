# Cohort Engine - High Level Design

**High-Level Design Document**

---

## 1. Overview

Cohort Engine is a real-time user segmentation platform. Teams define behavioral rules, and the platform automatically groups users into cohorts based on their activity.

### Problem

Business teams need to target specific user segments for campaigns and offers. Current batch-processed static lists become stale quickly and cannot react to real-time behavior.

### Solution

A streaming platform that:
- Accepts declarative rule definitions for user segmentation
- Evaluates rules continuously against live event streams
- Maintains cohort membership queryable in real-time

**Scope:** Single-tenant implementation. Multi-tenancy is a future enhancement.

---

## 2. Core Concepts

### Cohort

A dynamic group of users defined by behavioral criteria. Cohorts update automatically as user behavior changes.

### Entry Rule & Membership TTL

| Parameter | Required | Purpose |
|-----------|----------|---------|
| Entry Rule | Yes | Condition that adds a user to the cohort |
| Membership TTL | No | Duration after which user is automatically removed |

**TTL Behavior:**
- Countdown begins from the event timestamp that triggered entry
- No TTL = permanent membership
- Re-entry resets TTL to full duration

Cohort definitions are **immutable**. To modify, delete and recreate.

### Example Use Cases

| Use Case | Entry Rule | Membership TTL |
|----------|------------|----------------|
| Power Payers | 3+ bill_payment events in 5 min window | 10 minutes |
| High Spenders | bill_payment amount ≥ ₹50,000 in 5 min window | 30 minutes |
| Reward Hunters | 5+ reward_redemption events in 10 min window | 15 minutes |
| Referral Champions | 3+ referral_completed events | None (permanent) |

---

## 3. Architecture

![Cohort Engine Architecture](./architecture.png)

### Components

| Layer | Component | Responsibility |
|-------|-----------|----------------|
| Control | Cohort Admin | REST API for cohort CRUD and rule validation |
| Control | Job Orchestrator | Manages Flink job lifecycle via Kubernetes Operator |
| Control | PostgreSQL | Stores cohort definitions |
| Processing | Flink Jobs | Executes rules, emits membership changes (one job per cohort) |
| Processing | Membership Kafka | Buffers membership events for durability |
| Processing | Membership Consumer | Updates Redis with TTL |
| Query | Query API | Serves membership lookups |
| Query | Redis | In-memory membership state (ZSET with expiry scores) |

### External Dependencies

| System | Role |
|--------|------|
| Source Kafka | One topic per event type |
| Schema Registry | Schema validation for Avro |
| Events Service | Event catalog and topic discovery |

---

## 4. Data Flow

### Cohort Creation

```
Client → Cohort Admin → Validate Rule → Store in PostgreSQL
                ↓
         Job Orchestrator → Deploy Flink Job
```

### Event Processing

```
Source Kafka → Flink Job (SQL) → Membership Kafka → Membership Consumer → Redis
```

- Flink subscribes to event topics, executes generated SQL
- Membership changes written to Kafka (durability)
- Consumer updates Redis ZSET with expiry timestamp

### Membership Query

```
Client → Query API → Redis (ZRANGEBYSCORE)
```

Single Redis call returns active (non-expired) cohorts for a user.

### Cohort Lifecycle

| Action | Behavior |
|--------|----------|
| Pause | Suspend Flink job with savepoint |
| Resume | Restore from savepoint; choose `continue` (default) or `latest` offset |
| Delete | Async: terminate job → purge Redis → delete from PostgreSQL |

---

## 5. Design Decisions

| Decision | Choice | Rationale |
|----------|--------|-----------|
| Stream Processor | Apache Flink | Windowed aggregations, Flink SQL support |
| Rule Format | Structured JSON → SQL | Type-safe, no injection, schema-validated |
| Job Isolation | One job per cohort | Fault isolation, independent scaling |
| Membership Store | Redis ZSET | Sub-ms reads, score-based expiry filtering |
| Kafka Buffer | Between Flink and Redis | Durability, replay, decoupling |
| Delivery | At-least-once | Idempotent ZADD ensures correctness |

---

## 6. Non-Functional Requirements

| Metric | Target |
|--------|--------|
| Daily Active Users | 100 million |
| Concurrent Cohorts | 1,000+ |
| Query Latency | < 10 ms (p99) |
| Event-to-Membership Latency | < 5 seconds (p99) |
| Event Throughput | 100K events/sec |
| Uptime | 99.9% |

---

## 7. Assumptions

| Assumption | Implication |
|------------|-------------|
| Events registered in Schema Registry | Field validation at rule creation |
| Event timestamps reasonably ordered | Bounded out-of-order handling in windows |
