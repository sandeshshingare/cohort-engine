# Cohort Engine - Quick Start Guide

## Single Command Setup

The easiest way to run Cohort Engine is using the startup script:

### Fresh Start (Clean State)

Removes all data, cohorts, and memberships. Perfect for:
- First-time setup
- Testing from scratch
- Resetting everything

```bash
./scripts/start.sh fresh
```

**What it does:**
- ✅ Stops and removes all containers
- ✅ Deletes all volumes (Postgres, Redis, Kafka, Flink)
- ✅ Builds all Maven modules
- ✅ Starts all infrastructure services
- ✅ Registers Avro schemas
- ✅ Starts all application services
- ✅ Starts Flink cluster
- ✅ Starts UI

### Resume from Last State

Preserves all data, cohorts, and memberships. Perfect for:
- Continuing previous work
- Development workflow
- Production-like scenarios

```bash
./scripts/start.sh resume
```

**What it does:**
- ✅ Starts infrastructure services (if not running)
- ✅ Starts application services
- ✅ Starts Flink cluster
- ✅ Starts UI
- ✅ Preserves all existing data

## Service URLs

After startup, access these services:

### Core Services

| Service | URL | Description |
|---------|-----|-------------|
| **UI Dashboard** | http://localhost:3000 | Main user interface |
| **Cohort Admin API** | http://localhost:8080 | REST API for cohort management |
| **Query API** | http://localhost:8083 | Membership lookup API |
| **Event Simulator** | http://localhost:8090 | Test event generation |

### Monitoring & Operations

| Service | URL | Description |
|---------|-----|-------------|
| **Grafana** | http://localhost:3001 | Metrics dashboards (admin/admin) |
| **Prometheus** | http://localhost:9090 | Metrics aggregation |
| **Flink Dashboard** | http://localhost:8081 | Stream processing monitoring |
| **Kafka UI** | http://localhost:8089 | Kafka topic browser |

## Verify Setup

Check if all services are running:

```bash
# Check container status
docker-compose ps

# Check service health
curl http://localhost:8080/actuator/health
curl http://localhost:8083/actuator/health
curl http://localhost:8090/actuator/health
```

## Monitoring

Access the monitoring stack to observe system metrics and performance:

### Grafana Dashboards

Open http://localhost:3001 and login with:
- **Username**: `admin`
- **Password**: `admin`

**Available Dashboards:**
- **Cohort Engine Overview** - System-wide metrics and health
- **Flink Metrics** - Stream processing performance
- **Kafka Metrics** - Event streaming throughput
- **Redis Metrics** - Membership cache performance
- **PostgreSQL Metrics** - Database operations

### Prometheus Metrics

Access raw metrics at http://localhost:9090

**Key Metrics to Monitor:**
- `flink_taskmanager_job_task_operator_numRecordsIn` - Events processed
- `redis_connected_clients` - Active connections
- `kafka_server_brokertopicmetrics_messagesin_total` - Messages received
- Cohort-specific metrics available via application endpoints

### View Metrics via API

```bash
# Cohort Admin metrics
curl http://localhost:8080/actuator/prometheus

# Query API metrics
curl http://localhost:8083/actuator/prometheus

# Membership Consumer metrics
curl http://localhost:8082/actuator/prometheus
```

For detailed monitoring documentation, see [Monitoring Guide](platform-docs/monitoring.md).

## Common Commands

### Stop All Services

```bash
# Stop services (preserves data)
./scripts/stop.sh

# OR stop and remove containers (preserves volumes)
./scripts/stop.sh down

# OR stop, remove containers and volumes (deletes all data)
./scripts/stop.sh clean
```

### Alternative: Using Docker Compose Directly

```bash
# Stop services
docker-compose stop

# Stop and remove containers
docker-compose down

# Stop, remove containers and volumes
docker-compose down -v
```

### View Logs

```bash
# All services
docker-compose logs -f

# Specific service
docker-compose logs -f cohort-admin
docker-compose logs -f cohort-query-api
```

### Restart a Service

```bash
docker-compose restart cohort-admin
```

## Troubleshooting

### Services Not Starting

1. Check Docker is running: `docker ps`
2. Check ports are available: `lsof -i :8080`
3. Check logs: `docker-compose logs <service-name>`

### Fresh Start Issues

If fresh start fails:
```bash
# Manual cleanup
docker-compose down -v
docker volume prune -f
docker network prune -f
./scripts/start.sh fresh
```

### Build Issues

If build fails:
```bash
# Clean and rebuild
./mvnw clean
./mvnw package -DskipTests
```

## Next Steps

1. **Access the UI**: Open http://localhost:3000 in your browser
2. **Create a Cohort**: Use the UI dashboard to create and manage cohorts
3. **Generate Test Events**: Use the Event Simulator page in the UI or API
4. **Query Memberships**: Use the Membership Query page in the UI or Query API
5. **Monitor Processing**: Check Flink Dashboard at http://localhost:8081

## UI Features

The web dashboard provides:

- **Dashboard** - Overview of cohort statistics and system health
- **Cohort Management** - Create, view, pause, resume, and delete cohorts
- **Visual Rule Builder** - Intuitive interface for defining segmentation rules
- **Membership Query** - Check which cohorts users belong to
- **Event Simulator** - View event schemas and control test event generation

## Documentation

- [README.md](./README.md) - Complete platform documentation
- [Monitoring Guide](platform-docs/monitoring.md) - Observability and metrics
- [Monitoring Demo](platform-docs/monitoring-demo.md) - Monitoring walkthrough
- [Metrics Reference](platform-docs/metrics-reference.md) - Complete metrics catalog
- [Architecture Docs](platform-docs/) - High-level and low-level designs

