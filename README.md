# Cohort Engine

Real-time user segmentation platform that evaluates behavioral rules against live event streams to dynamically group users into cohorts.

> **🚀 Quick Start**: Run `./scripts/start.sh fresh` for a clean setup or `./scripts/start.sh resume` to continue from last state. See [QUICK_START.md](./QUICK_START.md) for details.

## Overview

Cohort Engine enables defining user segments based on complex behavioral patterns (e.g., "users who made 5+ payments over ₹500 in the last hour") and maintains membership state in real-time as events flow through the system.

**Key Features:**
- Modern web dashboard for cohort management and monitoring
- Declarative rule DSL with windowing, filtering, and aggregation
- Real-time stream processing with Apache Flink
- Dynamic schema discovery via Schema Registry
- TTL-based membership expiration
- Sub-millisecond membership lookups via Redis

## Architecture

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                              Control Layer                                   │
│  ┌─────────────────┐    ┌───────────────────┐    ┌──────────────────────┐  │
│  │  Cohort Admin   │───▶│  Job Orchestrator │───▶│    Flink Cluster     │  │
│  │   (REST API)    │    │ (Job Lifecycle)   │    │                      │  │
│  └────────┬────────┘    └───────────────────┘    └──────────────────────┘  │
│           │                                                                  │
│           ▼                                                                  │
│     ┌───────────┐                                                           │
│     │ PostgreSQL│  Cohort definitions & job state                           │
│     └───────────┘                                                           │
└─────────────────────────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────────────────────────┐
│                            Processing Layer                                  │
│  ┌───────────────┐    ┌─────────────────┐    ┌─────────────────────────┐   │
│  │ Event Topics  │───▶│   Flink Jobs    │───▶│  Membership Changes     │   │
│  │  (Kafka)      │    │ (per cohort)    │    │       (Kafka)           │   │
│  └───────────────┘    └─────────────────┘    └───────────┬─────────────┘   │
│                                                           │                  │
│                                              ┌────────────▼────────────┐    │
│                                              │ Membership Consumer     │    │
│                                              └────────────┬────────────┘    │
└───────────────────────────────────────────────────────────┼─────────────────┘

┌───────────────────────────────────────────────────────────┼─────────────────┐
│                              Query Layer                  │                  │
│  ┌─────────────────┐                         ┌───────────▼────────────┐    │
│  │   Query API     │◀───────────────────────▶│        Redis           │    │
│  │                 │                         │   (ZSET with TTL)      │    │
│  └─────────────────┘                         └────────────────────────┘    │
└─────────────────────────────────────────────────────────────────────────────┘
```

## Modules

| Module | Description | Port |
|--------|-------------|------|
| `cohort-common` | Shared DTOs, models, rule definitions | - |
| `cohort-admin` | Cohort CRUD API, rule validation | 8080 |
| `cohort-job-orchestrator` | Flink job deployment & lifecycle | 8084 |
| `cohort-flink-job` | Stream processing job (rule evaluation) | - |
| `cohort-membership-consumer` | Kafka → Redis membership writer | 8082 |
| `cohort-query-api` | Membership lookup API | 8083 |
| `cohort-event-simulator` | Test event generation | 8090 |
| `cohort-ui` | Web dashboard (React + TypeScript) | 3000 |
| `cohort-monitoring` | Prometheus, Grafana, exporters, dashboards | 9090, 3001 |

## Prerequisites

- Java 17+
- Maven 3.8+
- Node.js 18+ (for UI development)
- Docker & Docker Compose
- ~8GB RAM available for Docker

## Quick Start

### Option 1: Single Command Setup (Recommended)

The easiest way to start the platform:

```bash
# Start fresh - clean state, no cohorts, no memberships
./scripts/start.sh fresh

# OR resume from last state - preserves all data
./scripts/start.sh resume
```

This script will:
- Check prerequisites
- Build all modules (fresh mode only)
- Start all infrastructure services
- Start all application services
- Register schemas (fresh mode only)
- Start Flink cluster
- Start UI
- Show service status

### Option 2: Manual Setup

#### 1. Build

```bash
# Build Java modules
./mvnw clean package -DskipTests

# Build UI (optional - UI is built automatically in Docker)
cd cohort-ui && npm install && npm run build && cd ..
```

#### 2. Start All Services

```bash
docker-compose up -d
```

Wait ~60 seconds for all services to initialize.

### 3. Verify Services

```bash
# Check all containers are running
docker-compose ps

# Check Cohort Admin health
curl http://localhost:8080/actuator/health
```

### 4. Upload Flink Job JAR

```bash
curl -X POST -F "file=@cohort-flink-job/target/cohort-flink-job-1.0.0-SNAPSHOT.jar" \
  http://localhost:8084/api/v1/jobs/jar/upload
```

## Demo Workflow

### Option 1: Using the Web UI (Recommended)

1. **Access the Dashboard**: Open http://localhost:3000
2. **Create a Cohort**: Navigate to "Cohorts" → "Create Cohort"
3. **Configure Rules**: Use the visual rule builder to define segmentation criteria
4. **Generate Events**: Go to "Event Simulator" page to trigger test events
5. **Query Membership**: Use "Membership Query" page to check user cohorts

### Option 2: Using the API

#### Step 1: Create a Cohort

```bash
curl -X POST http://localhost:8080/api/v1/cohorts \
  -H "Content-Type: application/json" \
  -d '{
    "name": "power-payers",
    "description": "Users with 5+ payments >= 500 in 1 minute",
    "rule": {
      "window": { "type": "tumbling", "size": 1, "unit": "minutes" },
      "groups": [{
        "event": "bill_payment",
        "having": [
          { "fn": "count", "op": ">=", "value": 5 },
          { "fn": "avg", "field": "amount", "op": ">=", "value": 500 }
        ]
      }]
    },
    "ttlSeconds": 86400
  }'
```

#### Step 2: Trigger Test Events

```bash
# Generate qualifying events for a specific user
curl -X POST http://localhost:8090/api/simulator/trigger/power-payer/user_00001
```

#### Step 3: Query Membership

Wait 10-15 seconds for Flink processing, then:

```bash
curl http://localhost:8083/api/v1/users/user_00001/cohorts
```

Expected response:
```json
{
  "userId": "user_00001",
  "cohorts": [
    {
      "cohortId": "3e233b65-72d3-465d-a0e1-c8a497975436",
      "expiresAt": 1765478107000
    }
  ]
}
```

## Rule DSL

Cohort rules define behavioral patterns using:

| Component | Description |
|-----------|-------------|
| `window` | Time window (tumbling/sliding/session) |
| `groups` | Event groups to match |
| `filter` | Pre-aggregation field filters |
| `having` | Post-aggregation conditions |
| `match` | Multi-group logic (ALL/ANY) |

### Example Rules

**High-Value Customers:**
```json
{
  "window": { "type": "tumbling", "size": 10, "unit": "minutes" },
  "groups": [{
    "event": "bill_payment",
    "having": [
      { "fn": "sum", "field": "amount", "op": ">=", "value": 100000 }
    ]
  }]
}
```

**Frequent Players:**
```json
{
  "window": { "type": "tumbling", "size": 15, "unit": "minutes" },
  "groups": [{
    "event": "game_event",
    "having": [
      { "fn": "count", "op": ">=", "value": 10 }
    ]
  }]
}
```

## Service Endpoints

### Core Services

| Service | URL | Purpose |
|---------|-----|---------|
| **UI Dashboard** | http://localhost:3000 | Main user interface |
| Cohort Admin | http://localhost:8080 | Cohort CRUD |
| Job Orchestrator | http://localhost:8084 | Job management |
| Query API | http://localhost:8083 | Membership lookup |
| Event Simulator | http://localhost:8090 | Test data |

### Monitoring & Operations

| Service | URL | Purpose |
|---------|-----|---------|
| **Grafana** | http://localhost:3001 | Metrics dashboards (admin/admin) |
| **Prometheus** | http://localhost:9090 | Metrics aggregation |
| Flink Dashboard | http://localhost:8081 | Job monitoring |
| Kafka UI | http://localhost:8089 | Topic browser |
| Schema Registry | http://localhost:8085 | Schema management |

## API Reference

### Cohort Admin

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/v1/cohorts` | Create cohort |
| GET | `/api/v1/cohorts` | List cohorts |
| GET | `/api/v1/cohorts/{id}` | Get cohort |
| POST | `/api/v1/cohorts/{id}/pause` | Pause job |
| POST | `/api/v1/cohorts/{id}/resume` | Resume job |
| DELETE | `/api/v1/cohorts/{id}` | Delete cohort |

### Query API

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/v1/users/{userId}/cohorts` | Get user's cohorts |
| GET | `/api/v1/cohorts/{cohortId}/members` | List cohort members |
| POST | `/api/v1/memberships/batch` | Batch lookup |

### Event Simulator

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/simulator/start?eventsPerSecond=N` | Start generation |
| POST | `/api/simulator/stop` | Stop generation |
| GET | `/api/simulator/status` | Get stats |
| POST | `/api/simulator/trigger/power-payer/{userId}` | Trigger burst |

## Project Structure

```
cohort-engine/
├── cohort-common/          # Shared models and DTOs
│   └── src/main/java/
├── cohort-admin/           # Cohort management service
│   ├── Dockerfile
│   └── src/main/
├── cohort-job-orchestrator/       # Flink job lifecycle
│   ├── Dockerfile
│   └── src/main/
├── cohort-flink-job/              # Stream processing job
│   ├── Dockerfile
│   └── src/main/
├── cohort-membership-consumer/    # Kafka to Redis writer
│   ├── Dockerfile
│   └── src/main/
├── cohort-query-api/              # Membership lookup API
│   ├── Dockerfile
│   └── src/main/
├── cohort-event-simulator/        # Test event generator
│   ├── Dockerfile
│   └── src/main/
├── cohort-ui/              # Web dashboard (React + TypeScript)
│   ├── Dockerfile
│   ├── src/
│   ├── package.json
│   └── nginx.conf
├── schemas/                # Avro schemas
│   ├── bill_payment.avsc
│   ├── game_event.avsc
│   └── ...
├── scripts/                # Utility scripts
│   ├── start.sh            # Main startup script (fresh/resume modes)
│   ├── stop.sh             # Stop services script (stop/down/clean modes)
│   ├── register-schemas.sh  # Schema registration utility
│   └── create-cohorts.sh    # Sample cohort creation utility
├── platform-docs/          # Architecture documentation
│   ├── hld.md              # High-Level Design
│   └── lld.md              # Low-Level Design
├── docker-compose.yml      # Full stack deployment
├── pom.xml                 # Parent POM
└── README.md
```

## Configuration

### Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `DB_HOST` | postgres | PostgreSQL host |
| `DB_PORT` | 5432 | PostgreSQL port |
| `DB_NAME` | cohort_engine | Database name |
| `KAFKA_BOOTSTRAP_SERVERS` | kafka:29092 | Kafka brokers |
| `SCHEMA_REGISTRY_URL` | http://schema-registry:8081 | Schema Registry |
| `REDIS_HOST` | redis | Redis host |
| `REDIS_PORT` | 6379 | Redis port |

## Development

### Local Development (without Docker)

```bash
# Start only infrastructure
docker-compose up -d postgres redis zookeeper kafka schema-registry

# Run Java services individually
./mvnw spring-boot:run -pl cohort-admin
./mvnw spring-boot:run -pl cohort-job-orchestrator
./mvnw spring-boot:run -pl cohort-membership-consumer
./mvnw spring-boot:run -pl cohort-query-api

# Run UI separately (in another terminal)
cd cohort-ui
npm install
npm run dev
```

### Run Tests

```bash
./mvnw test
```

### Stop Services

```bash
# Stop services (preserves data)
./scripts/stop.sh

# Stop and remove containers (preserves volumes)
./scripts/stop.sh down

# Stop, remove containers and volumes (deletes all data)
./scripts/stop.sh clean
```

### Cleanup

```bash
# Using stop script
./scripts/stop.sh clean

# OR using docker-compose directly
docker-compose down -v
```

## Monitoring

### Grafana Dashboards

Access http://localhost:3001 (login: `admin`/`admin`) for pre-configured dashboards:

- **Cohort Engine Overview** - System health, throughput, latency
- **Flink Metrics** - Stream processing performance and checkpoints
- **Kafka Metrics** - Topic throughput, consumer lag, broker health
- **Redis Metrics** - Cache hit rates, memory usage, operations/sec
- **PostgreSQL Metrics** - Query performance, connections, transactions

### Prometheus Metrics

Access http://localhost:9090 for raw metrics and queries:

**Key Application Metrics:**
```promql
# Events processed per second
rate(flink_taskmanager_job_task_operator_numRecordsIn[1m])

# Membership query latency
histogram_quantile(0.95, rate(http_server_requests_seconds_bucket{uri="/api/v1/users/{userId}/cohorts"}[5m]))

# Redis operations
rate(redis_commands_processed_total[1m])

# Cohort count
cohort_admin_cohorts_total{status="RUNNING"}
```

### Metrics Endpoints

All Spring Boot services expose Prometheus metrics:

```bash
# Cohort Admin
curl http://localhost:8080/actuator/prometheus

# Query API
curl http://localhost:8083/actuator/prometheus

# Membership Consumer
curl http://localhost:8082/actuator/prometheus

# Job Orchestrator
curl http://localhost:8084/actuator/prometheus

# Event Simulator
curl http://localhost:8090/actuator/prometheus
```

### Infrastructure Monitoring

**Kafka Topics:**
| Topic | Purpose |
|-------|---------|
| `cohort-engine.bill-payment` | Payment events |
| `cohort-engine.game-event` | Game events |
| `cohort-engine.membership-changes` | Membership updates |
| `cohort-engine.job-status` | Job state changes |

View in Kafka UI: http://localhost:8089

**Redis Keys:**
```bash
# View all user cohort keys
docker exec cohort-redis redis-cli KEYS "user:*:cohorts"

# View specific user's cohorts with expiry
docker exec cohort-redis redis-cli ZRANGE "user:user_00001:cohorts" 0 -1 WITHSCORES

# Check Redis memory usage
docker exec cohort-redis redis-cli INFO memory
```

**Flink Jobs:**
Access http://localhost:8081 for:
- Running job list
- Task metrics
- Checkpoint statistics
- Backpressure monitoring
- Exception history

### Exporters

The platform includes Prometheus exporters for all infrastructure:

| Exporter | Port | Metrics |
|----------|------|---------|
| Redis Exporter | 9121 | Cache performance |
| PostgreSQL Exporter | 9187 | Database metrics |
| Kafka Exporter | 9308 | Broker and topic metrics |
| Flink JobManager | 9249 | Job metrics |
| Flink TaskManager | 9250 | Task metrics |

## Documentation

- [Quick Start Guide](./QUICK_START.md) - Getting started with Cohort Engine
- [High-Level Design](platform-docs/hld.md) - System architecture
- [Low-Level Design](platform-docs/lld.md) - Component details
- [Monitoring & Observability](platform-docs/monitoring.md) - Prometheus, Grafana, metrics, and alerting
- [Monitoring Demo Guide](platform-docs/monitoring-demo.md) - Demo walkthrough for monitoring
- [Metrics Reference](platform-docs/metrics-reference.md) - Complete metrics catalog

## Tech Stack

- **Java 17** - Primary language
- **Spring Boot 3.2** - Service framework
- **React 18 + TypeScript** - Frontend framework
- **Tailwind CSS** - UI styling
- **Apache Flink 1.18** - Stream processing
- **Apache Kafka** - Event streaming
- **PostgreSQL** - Cohort persistence
- **Redis** - Membership storage
- **Confluent Schema Registry** - Schema management
- **Docker** - Containerization

## License

MIT License
