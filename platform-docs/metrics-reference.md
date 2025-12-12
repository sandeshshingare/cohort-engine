# Cohort Engine Metrics Quick Reference

## Critical SLO Metrics

| Metric | SLO | Alert Threshold | Dashboard |
|--------|-----|----------------|-----------|
| Query API p99 Latency | < 10ms | > 10ms for 3min | Platform Overview, Query API Performance |
| Platform Uptime | 99.9% | < 99.9% | Platform Overview |
| Error Rate | < 0.1% | > 0.1% for 5min | Platform Overview |
| Kafka Consumer Lag | < 10K | > 10K for 3min | Platform Overview, Membership Pipeline |

## Service Health Metrics

### Cohort Admin Service (Port 8080)

| Metric | Type | Description | PromQL |
|--------|------|-------------|--------|
| `cohort_deployment_total` | Counter | Total cohort deployments | `sum(rate(cohort_deployment_total[5m]))` |
| `cohort_deployment_failed_total` | Counter | Failed deployments | `sum(rate(cohort_deployment_failed_total[5m]))` |
| `cohort_admin_deployment_duration_seconds` | Timer | Deployment latency | `histogram_quantile(0.99, rate(...[5m]))` |
| `cohort_admin_validation_errors` | Counter | Rule validation errors | `sum(rate(cohort_admin_validation_errors[5m]))` |
| `cohort_admin_cohorts_active` | Gauge | Active cohorts count | `cohort_admin_cohorts_active` |

### Query API Service (Port 8083)

| Metric | Type | Description | PromQL |
|--------|------|-------------|--------|
| `cohort_query_duration_seconds` | Timer | Query latency (SLO) | `histogram_quantile(0.99, rate(...[5m]))` |
| `cohort_query_batch_size` | Summary | Batch query size | `histogram_quantile(0.95, rate(...[5m]))` |
| `cohort_query_errors` | Counter | Query errors | `sum(rate(cohort_query_errors[5m])) by (error_type)` |
| `cohort_query_user_lookups` | Counter | Total user lookups | `sum(rate(cohort_query_user_lookups[5m]))` |
| `http_server_requests_seconds` | Timer | HTTP request duration | `rate(...{job="cohort-query-api"}[5m])` |

### Membership Consumer (Port 8082)

| Metric | Type | Description | PromQL |
|--------|------|-------------|--------|
| `cohort_consumer_records_consumed_total` | Counter | Records consumed | `rate(cohort_consumer_records_consumed_total[5m])` |
| `cohort_membership_updates_total` | Counter | Redis writes | `rate(cohort_membership_updates_total[5m])` |
| `cohort_consumer_processing_duration_seconds` | Timer | Batch processing time | `histogram_quantile(0.99, rate(...[5m]))` |
| `cohort_consumer_batch_size` | Gauge | Consumer batch size | `cohort_consumer_batch_size` |
| `cohort_consumer_errors_total` | Counter | Processing errors | `sum(rate(cohort_consumer_errors_total[5m])) by (error_type)` |

### Job Orchestrator (Port 8084)

| Metric | Type | Description | PromQL |
|--------|------|-------------|--------|
| `http_server_requests_seconds` | Timer | API latency | `rate(...{job="cohort-job-orchestrator"}[5m])` |

## Infrastructure Metrics

### Redis (Port 9121)

| Metric | Description | Alert Threshold | PromQL |
|--------|-------------|----------------|--------|
| `redis_memory_used_bytes` | Memory usage | > 85% of max | `redis_memory_used_bytes / redis_memory_max_bytes` |
| `redis_connected_clients` | Active connections | > 1000 | `redis_connected_clients` |
| `redis_commands_processed_total` | Command throughput | - | `rate(redis_commands_processed_total[5m])` |
| `redis_keyspace_hits_total` | Cache hits | - | `rate(redis_keyspace_hits_total[5m])` |
| `redis_keyspace_misses_total` | Cache misses | - | `rate(redis_keyspace_misses_total[5m])` |
| `redis_evicted_keys_total` | Evicted keys | > 0 | `rate(redis_evicted_keys_total[5m])` |
| `redis_db_keys` | Total keys | > 10M | `sum(redis_db_keys)` |

**Cache Hit Ratio**: `rate(redis_keyspace_hits_total[5m]) / (rate(redis_keyspace_hits_total[5m]) + rate(redis_keyspace_misses_total[5m]))`

### PostgreSQL (Port 9187)

| Metric | Description | Alert Threshold | PromQL |
|--------|-------------|----------------|--------|
| `pg_up` | Database availability | 0 | `pg_up` |
| `pg_stat_activity_count` | Active connections | > 80% of max | `pg_stat_activity_count` |
| `pg_stat_database_tup_fetched` | Rows fetched | - | `rate(pg_stat_database_tup_fetched[5m])` |
| `pg_stat_database_tup_inserted` | Rows inserted | - | `rate(pg_stat_database_tup_inserted[5m])` |

### Kafka (Port 9308)

| Metric | Description | Alert Threshold | PromQL |
|--------|-------------|----------------|--------|
| `kafka_brokers` | Active brokers | < 1 | `kafka_brokers` |
| `kafka_topic_partitions` | Total partitions | - | `kafka_topic_partitions` |
| `kafka_consumergroup_lag` | Consumer lag | > 10K | `kafka_consumergroup_lag{topic=~".*membership.*"}` |
| `kafka_consumergroup_members` | Consumer members | 0 | `kafka_consumergroup_members` |

## Flink Metrics (Port 8081)

| Metric | Description | Alert Threshold | PromQL |
|--------|-------------|----------------|--------|
| `flink_jobmanager_job_uptime` | Job uptime | - | `flink_jobmanager_job_uptime` |
| `flink_jobmanager_job_numRestarts` | Job restarts | > 5 in 1h | `increase(flink_jobmanager_job_numRestarts[1h])` |
| `flink_jobmanager_job_lastCheckpointDuration` | Checkpoint duration | > 60s | `flink_jobmanager_job_lastCheckpointDuration` |
| `flink_jobmanager_job_lastCheckpointSize` | Checkpoint size | > 1GB | `flink_jobmanager_job_lastCheckpointSize` |
| `flink_jobmanager_job_numberOfCompletedCheckpoints` | Successful checkpoints | - | `flink_jobmanager_job_numberOfCompletedCheckpoints` |
| `flink_jobmanager_job_numberOfFailedCheckpoints` | Failed checkpoints | > 10% | `rate(flink_jobmanager_job_numberOfFailedCheckpoints[5m])` |
| `flink_taskmanager_job_task_numRecordsInPerSecond` | Event throughput | < expected rate | `rate(flink_taskmanager_job_task_numRecordsInPerSecond[5m])` |
| `flink_taskmanager_job_task_backPressuredTimeMsPerSecond` | Backpressure % | > 50% | `(flink_taskmanager_job_task_backPressuredTimeMsPerSecond / 1000) * 100` |
| `flink_taskmanager_job_task_idleTimeMsPerSecond` | Idle % | > 80% | `(flink_taskmanager_job_task_idleTimeMsPerSecond / 1000) * 100` |

## JVM Metrics (All Services)

| Metric | Description | Alert Threshold | PromQL |
|--------|-------------|----------------|--------|
| `jvm_memory_used_bytes{area="heap"}` | Heap usage | > 85% | `jvm_memory_used_bytes{area="heap"} / jvm_memory_max_bytes{area="heap"}` |
| `jvm_memory_used_bytes{area="nonheap"}` | Non-heap usage | > 85% | `jvm_memory_used_bytes{area="nonheap"} / jvm_memory_max_bytes{area="nonheap"}` |
| `jvm_gc_pause_seconds` | GC pause duration | > 500ms | `histogram_quantile(0.99, rate(jvm_gc_pause_seconds_bucket[5m]))` |
| `jvm_threads_live` | Live threads | > 500 | `jvm_threads_live` |
| `hikaricp_connections_active` | Active DB connections | > pool_size * 0.8 | `hikaricp_connections_active` |
| `hikaricp_connections_pending` | Pending connections | > 5 | `hikaricp_connections_pending` |
| `hikaricp_connections_timeout_total` | Connection timeouts | > 0 | `rate(hikaricp_connections_timeout_total[5m])` |

## Business Metrics

| Metric | Description | Dashboard | PromQL |
|--------|-------------|-----------|--------|
| Active Cohorts | Running cohorts | Business Metrics | `count(flink_jobmanager_job_uptime > 0)` |
| Cohort Creation Rate | Deployments/hour | Business Metrics | `rate(cohort_deployment_total[1h]) * 3600` |
| Membership Updates | Updates/sec | Business Metrics | `sum(rate(cohort_membership_updates_total[5m]))` |
| Total Active Users | Unique users in cohorts | Business Metrics | `sum(redis_db_keys)` (proxy) |
| Validation Errors | Errors/hour | Business Metrics | `sum(increase(cohort_validation_errors_total[1h])) by (error_code)` |

## Useful PromQL Queries

### Top 10 Slowest Endpoints
```promql
topk(10, 
  histogram_quantile(0.99, 
    sum(rate(http_server_requests_seconds_bucket[5m])) by (le, uri)
  )
)
```

### Error Rate by Service
```promql
sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m])) by (job) 
/ 
sum(rate(http_server_requests_seconds_count[5m])) by (job)
```

### Kafka Lag by Partition
```promql
max(kafka_consumergroup_lag{topic=~".*membership.*"}) by (partition)
```

### Redis Memory Percentage
```promql
(redis_memory_used_bytes / redis_memory_max_bytes) * 100
```

### Flink Job Health Score
```promql
(
  count(flink_jobmanager_job_uptime > 0) 
  - 
  sum(rate(flink_jobmanager_job_numberOfFailedCheckpoints[5m]))
) / count(flink_jobmanager_job_uptime > 0)
```

### Query API SLO Compliance (%)
```promql
(
  sum(rate(http_server_requests_seconds_bucket{job="cohort-query-api", le="0.010"}[5m]))
  /
  sum(rate(http_server_requests_seconds_count{job="cohort-query-api"}[5m]))
) * 100
```

### Average Batch Processing Time
```promql
rate(cohort_consumer_processing_duration_seconds_sum[5m]) 
/ 
rate(cohort_consumer_processing_duration_seconds_count[5m])
```

## Alert Rules Summary

### Critical (Immediate Action)
- QueryAPILatencyViolation (p99 > 10ms)
- ServiceDown (service unavailable)
- DatabaseConnectionFailures (connection timeouts)

### Warning (Investigate Soon)
- KafkaConsumerLagHigh (lag > 10K)
- RedisMemoryHigh (memory > 85%)
- DBConnectionPoolExhausted (pending > 5)
- JVMHeapMemoryHigh (heap > 85%)
- HighCheckpointFailureRate (>10% failures)

### Business
- HighCohortFailureRate (deployment failures > 10%)
- MembershipUpdatesStalled (no updates for 10min)
- FrequentFlinkJobRestarts (>2 restarts/hour)

## Metric Naming Conventions

```
Format: {component}.{subsystem}.{metric_name}[.{unit}]

Components:
- cohort.admin.*
- cohort.query.*
- cohort.consumer.*
- cohort.membership.*
- cohort.orchestrator.*

Units:
- .seconds (duration)
- .total (counter)
- .bytes (memory/data size)
- No suffix for gauges
```

## Dashboard URLs

| Dashboard | Purpose | Key Metrics |
|-----------|---------|-------------|
| Platform Overview | Health & SLO tracking | Service status, SLO compliance, infrastructure |
| Query API Performance | Latency deep-dive | p50/p95/p99, heatmap, Redis performance |
| Membership Pipeline | E2E pipeline health | Kafka lag, Flink jobs, consumer metrics |
| Business Metrics | Product insights | Cohort activity, membership stats, event processing |

## Quick Checks

### Is the platform healthy?
```bash
curl -s http://localhost:9090/api/v1/query?query=up | jq '.data.result[] | {job:.metric.job, status:.value[1]}'
```

### What's the current query latency?
```bash
curl -s 'http://localhost:9090/api/v1/query?query=histogram_quantile(0.99,rate(http_server_requests_seconds_bucket{job="cohort-query-api"}[5m]))' | jq '.data.result[0].value[1]'
```

### Any active alerts?
```bash
curl -s http://localhost:9090/api/v1/alerts | jq '.data.alerts[] | {alert:.labels.alertname, state:.state}'
```

### Consumer lag?
```bash
curl -s 'http://localhost:9090/api/v1/query?query=max(kafka_consumergroup_lag)' | jq '.data.result[0].value[1]'
```

