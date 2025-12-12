#!/bin/bash

# Cohort Engine Demo Startup Script
# Builds latest codebase, starts containers with proper dependencies,
# uploads Flink JAR, registers schemas, and verifies readiness

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(dirname "$SCRIPT_DIR")"

cd "$PROJECT_DIR"

# Constants
FLINK_JAR_PATH="cohort-flink-job/target/cohort-flink-job-1.0.0-SNAPSHOT.jar"
REQUIRED_SCHEMAS=("bill-payment-value" "reward-redemption-value" "referral-completed-value" "game-event-value" "cohort-engine.membership-changes-value")
EXPECTED_MIGRATION_COUNT=1

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
CYAN='\033[0;36m'
NC='\033[0m' # No Color

log() { echo -e "${GREEN}[✓]${NC} $1"; }
warn() { echo -e "${YELLOW}[!]${NC} $1"; }
error() { echo -e "${RED}[✗]${NC} $1"; }
info() { echo -e "${BLUE}[i]${NC} $1"; }
step() { echo -e "${CYAN}[→]${NC} $1"; }

# Check prerequisites
check_prerequisites() {
    step "Checking prerequisites..."
    
    if ! command -v docker &> /dev/null; then
        error "Docker is not installed. Please install Docker first."
        exit 1
    fi
    
    if ! docker ps &> /dev/null; then
        error "Docker daemon is not running. Please start Docker first."
        exit 1
    fi
    
    if ! command -v docker-compose &> /dev/null && ! docker compose version &> /dev/null; then
        error "Docker Compose is not installed"
        exit 1
    fi
    
    # Use docker compose (v2) if available, otherwise docker-compose (v1)
    if docker compose version &> /dev/null; then
        DOCKER_COMPOSE="docker compose"
    else
        DOCKER_COMPOSE="docker-compose"
    fi
    
    # Check for jq (needed for schema registration)
    if ! command -v jq &> /dev/null; then
        warn "jq not found. It will be needed for schema registration."
        if [[ "$OSTYPE" == "darwin"* ]]; then
            if command -v brew &> /dev/null; then
                info "Installing jq via brew..."
                brew install jq 2>/dev/null || warn "Failed to install jq. Please install manually: brew install jq"
            fi
        fi
    fi
    
    log "Prerequisites OK"
}

# Build all modules with latest code
build_all_modules() {
    step "Building all Maven modules with parallel compilation..."
    step "Running: mvn clean package -T 1C (multi-threaded build)..."
    if [ -f "./mvnw" ]; then
        ./mvnw clean package -DskipTests -T 1C -q
    elif command -v mvn &> /dev/null; then
        mvn clean package -DskipTests -T 1C -q
    else
        error "Maven not found. Please install Maven or use ./mvnw"
        exit 1
    fi
    log "All modules built successfully (latest code ready)"
}

# Wait for service to be healthy
wait_for_service() {
    local service_name=$1
    local health_url=$2
    local max_attempts=${3:-30}
    local attempt=1
    
    step "Waiting for $service_name to be ready..."
    
    while [ $attempt -le $max_attempts ]; do
        if curl -sf "$health_url" > /dev/null 2>&1; then
            log "$service_name is ready"
            return 0
        fi
        echo -n "."
        sleep 2
        attempt=$((attempt + 1))
    done
    
    error "$service_name failed to become ready after $max_attempts attempts"
    return 1
}

# Wait for container to be healthy
wait_for_container_health() {
    local container_name=$1
    local max_attempts=${2:-30}
    local attempt=1
    
    step "Waiting for $container_name to be healthy..."
    
    while [ $attempt -le $max_attempts ]; do
        local health=$(docker inspect --format='{{.State.Health.Status}}' "$container_name" 2>/dev/null || echo "none")
        if [ "$health" = "healthy" ]; then
            log "$container_name is healthy"
            return 0
        fi
        echo -n "."
        sleep 2
        attempt=$((attempt + 1))
    done
    
    warn "$container_name may not be fully healthy yet"
    return 1
}

# Wait for multiple services in parallel (faster than sequential)
wait_for_services_parallel() {
    local services=("$@")
    local pids=()
    local names=()
    
    step "Starting parallel health checks for ${#services[@]} services..."
    
    # Start all health checks in background
    for service_info in "${services[@]}"; do
        IFS='|' read -r url name timeout <<< "$service_info"
        names+=("$name")
        (
            local attempts=0
            local max_attempts=$((timeout / 2))
            while [ $attempts -lt $max_attempts ]; do
                if curl -sf "$url" > /dev/null 2>&1; then
                    exit 0
                fi
                sleep 2
                attempts=$((attempts + 1))
            done
            exit 1
        ) &
        pids+=($!)
    done
    
    # Wait for all background jobs and report results
    local all_success=true
    for i in "${!pids[@]}"; do
        if wait ${pids[$i]}; then
            log "${names[$i]} is ready"
        else
            error "${names[$i]} failed to become ready"
            all_success=false
        fi
    done
    
    [ "$all_success" = true ]
}

# Start infrastructure services (foundation layer)
start_infrastructure() {
    step "Starting infrastructure services (Postgres, Redis, Zookeeper)..."
    $DOCKER_COMPOSE up -d postgres redis zookeeper
    
    # Wait for Postgres health
    wait_for_container_health "cohort-postgres" 30
    
    # Wait for Redis health
    wait_for_container_health "cohort-redis" 30
    
    # Wait for Zookeeper (no healthcheck, use port check)
    step "Waiting for Zookeeper..."
    local zk_ready=false
    for i in {1..30}; do
        if docker exec cohort-zookeeper nc -z localhost 2181 &>/dev/null 2>&1; then
            log "Zookeeper is ready"
            zk_ready=true
            break
        fi
        sleep 2
    done
    
    if [ "$zk_ready" = false ]; then
        error "Zookeeper failed to become ready"
        return 1
    fi
    
    log "Infrastructure foundation ready"
}

# Start Kafka (depends on Zookeeper)
start_kafka() {
    step "Starting Kafka (depends on Zookeeper)..."
    $DOCKER_COMPOSE up -d kafka
    
    # Wait for Kafka health
    wait_for_container_health "cohort-kafka" 60
    
    # Verify Kafka is operational
    step "Verifying Kafka is operational..."
    for i in {1..30}; do
        if docker exec cohort-kafka kafka-topics --bootstrap-server localhost:29092 --list &>/dev/null 2>&1; then
            log "Kafka is operational"
            return 0
        fi
        sleep 2
    done
    
    error "Kafka failed to become operational"
    return 1
}

# Start Schema Registry (depends on Kafka)
start_schema_registry() {
    step "Starting Schema Registry (depends on Kafka)..."
    $DOCKER_COMPOSE up -d schema-registry
    
    # Wait for Schema Registry health
    wait_for_container_health "cohort-schema-registry" 30
    
    # Verify Schema Registry is accessible
    wait_for_service "Schema Registry" "http://localhost:8085/subjects" 30
    
    log "Schema Registry ready"
}

# Register schemas in Schema Registry
# Note: Schema Registry handles versioning - if schema changed, new version is created
register_schemas() {
    step "Registering/updating Avro schemas with Schema Registry..."
    
    if [ ! -f "$SCRIPT_DIR/register-schemas.sh" ]; then
        error "Schema registration script not found at $SCRIPT_DIR/register-schemas.sh"
        return 1
    fi
    
    # Check if jq is available
    if ! command -v jq &> /dev/null; then
        error "jq is required for schema registration but not found"
        error "Please install jq: brew install jq (macOS) or sudo apt-get install jq (Linux)"
        return 1
    fi
    
    # Run schema registration script (always runs to ensure latest schemas)
    if bash "$SCRIPT_DIR/register-schemas.sh"; then
        log "Schema registration completed (latest schemas active)"
        verify_schemas
        return $?
    else
        error "Schema registration failed"
        return 1
    fi
}

# Verify schemas are registered
verify_schemas() {
    step "Verifying registered schemas..."
    local existing_schemas=$(curl -s "http://localhost:8085/subjects" 2>/dev/null)
    local missing_schemas=()
    
    for schema in "${REQUIRED_SCHEMAS[@]}"; do
        if echo "$existing_schemas" | grep -q "$schema"; then
            log "Schema '$schema' is registered"
        else
            error "Schema '$schema' is missing"
            missing_schemas+=("$schema")
        fi
    done
    
    if [ ${#missing_schemas[@]} -eq 0 ]; then
        log "All required schemas verified"
        return 0
    else
        warn "Missing schemas: ${missing_schemas[*]}"
        return 1
    fi
}

# Start application services (depends on infrastructure)
start_application_services() {
    step "Starting application services (depends on infrastructure)..."
    
    # Start services that depend on infrastructure
    # Note: cohort-admin includes Flyway migrations that run automatically on startup
    $DOCKER_COMPOSE up -d cohort-admin cohort-job-orchestrator cohort-membership-consumer cohort-query-api cohort-event-simulator
    
    # Wait for services to be healthy in parallel (saves ~150s vs sequential)
    # Format: "url|name|timeout"
    local app_services=(
        "http://localhost:8080/actuator/health|Cohort Admin|60"
        "http://localhost:8083/actuator/health|Query API|60"
        "http://localhost:8084/actuator/health|Job Orchestrator|60"
        "http://localhost:8090/actuator/health|Event Simulator|30"
    )
    
    if wait_for_services_parallel "${app_services[@]}"; then
        log "Application services ready (database migrations applied automatically)"
    else
        warn "Some application services may not be fully ready"
    fi
    
    # Verify database migrations
    verify_database_migrations
}

# Verify database migrations ran successfully
verify_database_migrations() {
    step "Verifying database migrations..."
    
    local timeout=30
    local interval=2
    local elapsed=0
    
    while [ $elapsed -lt $timeout ]; do
        local migration_count=$(docker exec cohort-postgres psql -U postgres -d cohort_engine -t -c \
            "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true;" 2>/dev/null | tr -d ' ')
        
        if [ -n "$migration_count" ] && [ "$migration_count" -ge "$EXPECTED_MIGRATION_COUNT" ]; then
            log "Database migrations verified: $migration_count migrations applied"
            
            docker exec cohort-postgres psql -U postgres -d cohort_engine -t -c \
                "SELECT version, description, installed_on FROM flyway_schema_history ORDER BY installed_rank;" 2>/dev/null | \
                while IFS='|' read -r version description installed; do
                    if [ -n "$version" ]; then
                        info "  ✓ V${version} - ${description} (${installed})"
                    fi
                done
            return 0
        fi
        
        if [ -n "$migration_count" ]; then
            info "Waiting for migrations... ($migration_count/$EXPECTED_MIGRATION_COUNT completed)"
        fi
        
        sleep $interval
        elapsed=$((elapsed + interval))
    done
    
    warn "Migration verification timeout after ${timeout}s"
        warn "Found: $migration_count migrations (expected: $EXPECTED_MIGRATION_COUNT)"
        warn "Expected: V1 (initial_schema with all indexes and optimizations)"
    return 1
}

# Start Flink cluster (depends on infrastructure)
start_flink_cluster() {
    step "Starting Flink cluster (depends on infrastructure)..."
    
    # Ensure Flink JAR is built
    if [ ! -f "$FLINK_JAR_PATH" ]; then
        error "Flink JAR not found at $FLINK_JAR_PATH"
        error "Building Flink job..."
        if [ -f "./mvnw" ]; then
            ./mvnw clean package -pl cohort-flink-job -am -DskipTests -q
        elif command -v mvn &> /dev/null; then
            mvn clean package -pl cohort-flink-job -am -DskipTests -q
        else
            error "Maven not found. Cannot build Flink JAR."
            exit 1
        fi
    fi
    
    # Start Flink services
    $DOCKER_COMPOSE up -d flink-jobmanager flink-taskmanager
    
    # Wait for Flink JobManager to be ready
    step "Waiting for Flink JobManager..."
    wait_for_service "Flink Dashboard" "http://localhost:8081/overview" 60
    
    # Flink is ready immediately after health check passes
    log "Flink cluster started"
}

# Start monitoring stack (Prometheus, Grafana, exporters)
start_monitoring() {
    step "Starting monitoring stack (Prometheus, Grafana, exporters)..."
    
    # Start monitoring services
    $DOCKER_COMPOSE up -d prometheus grafana redis-exporter postgres-exporter kafka-exporter
    
    # Wait for monitoring services in parallel
    local monitoring_services=(
        "http://localhost:9090/-/ready|Prometheus|30"
        "http://localhost:3001/api/health|Grafana|30"
    )
    
    if wait_for_services_parallel "${monitoring_services[@]}"; then
        log "Monitoring stack started"
    else
        warn "Some monitoring services may not be fully ready"
    fi
    info "  • Grafana dashboards: http://localhost:3001 (admin/admin)"
    info "  • Prometheus: http://localhost:9090"
}

# Upload Flink JAR to Flink cluster
upload_flink_jar() {
    step "Uploading latest Flink JAR to Flink cluster..."
    
    if [ ! -f "$FLINK_JAR_PATH" ]; then
        error "Flink JAR not found: $FLINK_JAR_PATH"
        return 1
    fi
    
    # Use absolute path for the JAR file
    local abs_jar_path="$(cd "$(dirname "$FLINK_JAR_PATH")" && pwd)/$(basename "$FLINK_JAR_PATH")"
    local jar_name=$(basename "$FLINK_JAR_PATH")
    
    # Check for existing JARs and delete them to ensure latest code is deployed
    step "Checking for existing Flink JARs..."
    local existing_jars=$(curl -s "http://localhost:8081/jars" 2>&1)
    
    if echo "$existing_jars" | grep -q "cohort-flink-job"; then
        info "Found existing cohort-flink-job JARs, removing them to deploy latest code..."
        
        # Extract all JAR IDs for cohort-flink-job
        local jar_ids=$(echo "$existing_jars" | jq -r '.files[] | select(.name | contains("cohort-flink-job")) | .id' 2>/dev/null)
        
        if [ -n "$jar_ids" ]; then
            while IFS= read -r jar_id; do
                if [ -n "$jar_id" ]; then
                    info "Deleting old JAR: $jar_id"
                    curl -s -X DELETE "http://localhost:8081/jars/$jar_id" > /dev/null 2>&1 || warn "Failed to delete $jar_id"
                fi
            done <<< "$jar_ids"
            log "Old JARs removed"
            sleep 1
        fi
    fi
    
    # Upload JAR using curl with retry logic
    step "Uploading JAR: $jar_name..."
    local max_upload_attempts=5
    local upload_attempt=1
    local upload_success=false
    
    while [ $upload_attempt -le $max_upload_attempts ]; do
        local upload_response=$(curl -s -X POST -H "Expect:" -F "jarfile=@$abs_jar_path" "http://localhost:8081/jars/upload" 2>&1)
        
        if echo "$upload_response" | grep -q '"filename"'; then
            local jar_id=$(echo "$upload_response" | jq -r '.filename' 2>/dev/null | xargs basename || echo "unknown")
            log "Flink JAR uploaded successfully with ID: $jar_id"
            upload_success=true
            break
        elif echo "$upload_response" | grep -qi "already exists\|duplicate"; then
            warn "JAR still exists after deletion attempt, forcing re-upload..."
            sleep 2
            upload_attempt=$((upload_attempt + 1))
        else
            warn "Upload attempt $upload_attempt/$max_upload_attempts failed"
            if [ $upload_attempt -lt $max_upload_attempts ]; then
                sleep 3
                upload_attempt=$((upload_attempt + 1))
            else
                error "Failed to upload JAR after $max_upload_attempts attempts"
                error "Response: $(echo "$upload_response" | head -c 200)"
                return 1
            fi
        fi
    done
    
    if [ "$upload_success" = false ]; then
        error "JAR upload failed - jobs may not be able to deploy"
        return 1
    fi
    
    # Verify upload by listing JARs
    step "Verifying JAR upload..."
    sleep 2
    local verify_jars=$(curl -s "http://localhost:8081/jars" 2>&1)
    if echo "$verify_jars" | grep -q "cohort-flink-job"; then
        log "JAR upload verified successfully"
    else
        warn "JAR upload verification failed - JAR may not be accessible"
    fi
    
    log "Flink JAR ready for job deployment (latest code deployed)"
}

# Start UI (depends on application services)
start_ui() {
    step "Starting Cohort UI (depends on application services)..."
    $DOCKER_COMPOSE up -d cohort-ui kafka-ui
    
    # UI is ready quickly, reduced wait time
    sleep 2
    
    # Verify UI is accessible
    if curl -sf "http://localhost:3000" > /dev/null 2>&1; then
        log "Cohort UI is accessible"
    else
        warn "Cohort UI may not be fully ready yet"
    fi
    
    log "UI services started"
}

# Verify bootstrap data is available
verify_bootstrap_data() {
    step "Verifying bootstrap data availability..."
    
    local all_ready=true
    
    # Verify schemas are registered
    if ! verify_schemas; then
        all_ready=false
    fi
    
    # Verify Flink JAR is uploaded
    step "Verifying Flink JAR..."
    local flink_jars=$(curl -s "http://localhost:8081/jars" 2>/dev/null)
    if echo "$flink_jars" | grep -q "cohort-flink-job"; then
        log "Flink JAR is uploaded"
    else
        error "Flink JAR is not uploaded"
        all_ready=false
    fi
    
    # Verify services are healthy
    if ! verify_service_health; then
        all_ready=false
    fi
    
    if [ "$all_ready" = true ]; then
        log "All bootstrap data verified"
        return 0
    else
        error "Some bootstrap data is missing or services are unhealthy"
        return 1
    fi
}

# Verify service health with retry logic
verify_service_health() {
    step "Verifying service health..."
    local services=(
        "http://localhost:8080/actuator/health|Cohort Admin"
        "http://localhost:8083/actuator/health|Query API"
        "http://localhost:8084/actuator/health|Job Orchestrator"
        "http://localhost:8090/actuator/health|Event Simulator"
    )
    
    local timeout=60  # Increased to 60s for services with migrations/health checks
    local interval=3
    local elapsed=0
    
    while [ $elapsed -lt $timeout ]; do
        local all_healthy=true
        
        for service_info in "${services[@]}"; do
            IFS='|' read -r url name <<< "$service_info"
            if ! curl -sf "$url" > /dev/null 2>&1; then
                all_healthy=false
                break
            fi
        done
        
        if [ "$all_healthy" = true ]; then
            for service_info in "${services[@]}"; do
                IFS='|' read -r url name <<< "$service_info"
                log "$name is healthy"
            done
            return 0
        fi
        
        info "Waiting for services to become healthy..."
        sleep $interval
        elapsed=$((elapsed + interval))
    done
    
    # Timeout reached, report individual service status
    local has_unhealthy=false
    for service_info in "${services[@]}"; do
        IFS='|' read -r url name <<< "$service_info"
        if curl -sf "$url" > /dev/null 2>&1; then
            log "$name is healthy"
        else
            error "$name is not healthy"
            has_unhealthy=true
        fi
    done
    
    if [ "$has_unhealthy" = true ]; then
        return 1
    fi
    return 0
}

# Show final status
show_status() {
    echo ""
    info "═══════════════════════════════════════════════════════════"
    info "                    Setup Complete - Service Status"
    info "═══════════════════════════════════════════════════════════"
    echo ""
    
    # Check each service
    services=(
        "Cohort Admin|8080|http://localhost:8080/actuator/health"
        "Query API|8083|http://localhost:8083/actuator/health"
        "Job Orchestrator|8084|http://localhost:8084/actuator/health"
        "Event Simulator|8090|http://localhost:8090/actuator/health"
        "Flink Dashboard|8081|http://localhost:8081/overview"
        "Schema Registry|8085|http://localhost:8085/subjects"
        "Kafka UI|8089|http://localhost:8089"
        "Prometheus|9090|http://localhost:9090/-/ready"
        "Grafana|3001|http://localhost:3001/api/health"
        "UI|3000|http://localhost:3000"
    )
    
    for service_info in "${services[@]}"; do
        IFS='|' read -r name port url <<< "$service_info"
        if curl -sf "$url" > /dev/null 2>&1; then
            echo -e "  ${GREEN}✓${NC} $name (http://localhost:$port) - ${GREEN}UP${NC}"
        else
            echo -e "  ${RED}✗${NC} $name (http://localhost:$port) - ${RED}DOWN${NC}"
        fi
    done
    
    # Check event simulator status
    echo ""
    step "Event Simulator Status:"
    local sim_status=$(curl -s "http://localhost:8090/api/simulator/status" 2>/dev/null)
    if [ -n "$sim_status" ]; then
        local running=$(echo "$sim_status" | jq -r '.running' 2>/dev/null || echo "false")
        local eps=$(echo "$sim_status" | jq -r '.eventsPerSecond' 2>/dev/null || echo "0")
        local total=$(echo "$sim_status" | jq -r '.totalPublished' 2>/dev/null || echo "0")
        if [ "$running" = "true" ]; then
            echo -e "  ${GREEN}✓${NC} Running at $eps events/second (Total: $total events)"
        else
            echo -e "  ${YELLOW}○${NC} Stopped (Total: $total events)"
            echo -e "  ${BLUE}i${NC} Start with: curl -X POST http://localhost:8090/api/simulator/start?eventsPerSecond=10"
        fi
    else
        echo -e "  ${RED}✗${NC} Status unavailable"
    fi
    
    echo ""
    info "═══════════════════════════════════════════════════════════"
    info "                    Quick Links"
    info "═══════════════════════════════════════════════════════════"
    echo ""
    echo "  • UI Dashboard:     http://localhost:3000"
    echo "  • Flink Dashboard:  http://localhost:8081"
    echo "  • Kafka UI:         http://localhost:8089"
    echo "  • Schema Registry:  http://localhost:8085"
    echo ""
}

# Clean everything for fresh start
clean_fresh() {
    local skip_confirm=${1:-false}
    
    if [ "$skip_confirm" != "true" ]; then
        warn "Starting FRESH deployment - all data will be removed!"
        read -p "Are you sure? (yes/no): " confirm
        
        if [ "$confirm" != "yes" ]; then
            info "Cancelled. Exiting."
            exit 0
        fi
    else
        warn "Starting FRESH deployment - all data will be removed! (auto-confirmed)"
    fi
    
    step "Stopping all containers..."
    $DOCKER_COMPOSE down -v --remove-orphans 2>/dev/null || true
    
    step "Removing all volumes..."
    docker volume ls | grep -E "cohort-engine|cohort_" | awk '{print $2}' | xargs -r docker volume rm 2>/dev/null || true
    
    step "Cleaning up Docker networks..."
    docker network prune -f 2>/dev/null || true
    
    log "Cleanup complete - ready for fresh start"
}

# Main function
main() {
    local mode=${1:-resume}
    local skip_confirm=false
    
    # Check for -y or --yes flag
    if [ "$1" == "-y" ] || [ "$1" == "--yes" ]; then
        mode="fresh"
        skip_confirm=true
    elif [ "$2" == "-y" ] || [ "$2" == "--yes" ]; then
        skip_confirm=true
    fi
    
    echo ""
    info "═══════════════════════════════════════════════════════════"
    info "          Cohort Engine Demo Startup Script"
    info "═══════════════════════════════════════════════════════════"
    echo ""
    
    check_prerequisites
    
    if [ "$mode" == "fresh" ]; then
        clean_fresh "$skip_confirm"
        # Always build, register schemas, and upload latest JAR
        build_all_modules                # Rebuilds all modules with latest code
        start_infrastructure
        start_kafka
        start_schema_registry
        register_schemas                 # Registers/updates all schemas
        start_application_services
        start_flink_cluster
        upload_flink_jar                 # Deletes old JARs and uploads latest
        start_monitoring                 # Start Prometheus, Grafana, exporters
        start_ui
        log "Fresh deployment complete!"
    elif [ "$mode" == "resume" ]; then
        info "Resuming from last state..."
        # Always build, register schemas, and upload latest JAR (same as fresh, but keeps data)
        build_all_modules                # Rebuilds all modules with latest code
        start_infrastructure
        start_kafka
        start_schema_registry
        register_schemas                 # Registers/updates all schemas
        start_application_services
        start_flink_cluster
        upload_flink_jar                 # Deletes old JARs and uploads latest
        start_monitoring                 # Start Prometheus, Grafana, exporters
        start_ui
        log "Services resumed with latest code!"
    else
        error "Invalid mode: $mode"
        echo ""
        echo "Usage: $0 [fresh|resume] [-y|--yes]"
        echo ""
        echo "Modes:"
        echo "  fresh   - Clean start (removes all data, deploys latest code)"
        echo "  resume  - Resume from last state (preserves data, deploys latest code)"
        echo ""
        echo "Note: Both modes always:"
        echo "  • Rebuild all modules with latest code"
        echo "  • Register/update all schemas"
        echo "  • Upload latest Flink JAR (old JARs are deleted)"
        echo ""
        echo "Options:"
        echo "  -y, --yes  - Skip confirmation prompt (for fresh mode)"
        echo ""
        echo "Examples:"
        echo "  $0 fresh        # Fresh start with confirmation"
        echo "  $0 fresh -y     # Fresh start without confirmation"
        echo "  $0 resume       # Resume with latest code"
        echo ""
        exit 1
    fi
    
    # Quick stabilization check (reduced from 10s to 3s)
    step "Finalizing setup..."
    sleep 3
    
    # Verify bootstrap data and readiness
    if verify_bootstrap_data; then
        log "Setup verified and ready!"
    else
        warn "Setup completed but some verifications failed"
        warn "Please check the service status below"
    fi
    
    show_status
    
    echo ""
    log "Setup complete!"
    echo ""
    info "Quick Links:"
    info "  • Platform UI:  http://localhost:3000"
    info "  • Grafana:      http://localhost:3001 (admin/admin)"
    info "  • Prometheus:   http://localhost:9090"
    info "  • Flink:        http://localhost:8081"
    info "  • Kafka UI:     http://localhost:8089"
    echo ""
}

# Run main function
main "$@"
