#!/bin/bash

# Cohort Engine Demo Startup Script
# Builds latest codebase, starts containers with proper dependencies,
# uploads Flink JAR, registers schemas, and verifies readiness

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(dirname "$SCRIPT_DIR")"

cd "$PROJECT_DIR"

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
    step "Building all Maven modules with latest code..."
    if [ -f "./mvnw" ]; then
        ./mvnw clean package -DskipTests -q
    elif command -v mvn &> /dev/null; then
        mvn clean package -DskipTests -q
    else
        error "Maven not found. Please install Maven or use ./mvnw"
        exit 1
    fi
    log "All modules built successfully"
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
    for i in {1..30}; do
        if docker exec cohort-zookeeper nc -z localhost 2181 &>/dev/null 2>&1; then
            log "Zookeeper is ready"
            break
        fi
        sleep 2
    done
    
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
register_schemas() {
    step "Registering Avro schemas with Schema Registry..."
    
    # Ensure Schema Registry is ready
    wait_for_service "Schema Registry" "http://localhost:8085/subjects" 30
    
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
    
    # Run schema registration script
    if bash "$SCRIPT_DIR/register-schemas.sh"; then
        log "Schema registration completed successfully"
        
        # Verify schemas were registered
        step "Verifying registered schemas..."
        local existing_schemas=$(curl -s "http://localhost:8085/subjects" 2>/dev/null)
        local required_schemas=("bill-payment-value" "reward-redemption-value" "referral-completed-value" "game-event-value" "cohort-engine.membership-changes-value")
        local missing_schemas=()
        
        for schema in "${required_schemas[@]}"; do
            if ! echo "$existing_schemas" | grep -q "$schema"; then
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
    else
        error "Schema registration failed"
        return 1
    fi
}

# Start application services (depends on infrastructure)
start_application_services() {
    step "Starting application services (depends on infrastructure)..."
    
    # Start services that depend on infrastructure
    $DOCKER_COMPOSE up -d cohort-admin cohort-job-orchestrator cohort-membership-consumer cohort-query-api cohort-event-simulator
    
    # Wait for services to be healthy
    wait_for_service "Cohort Admin" "http://localhost:8080/actuator/health" 60
    wait_for_service "Query API" "http://localhost:8083/actuator/health" 60
    wait_for_service "Job Orchestrator" "http://localhost:8084/actuator/health" 60
    wait_for_service "Event Simulator" "http://localhost:8090/actuator/health" 30
    
    log "Application services ready"
}

# Start Flink cluster (depends on infrastructure)
start_flink_cluster() {
    step "Starting Flink cluster (depends on infrastructure)..."
    
    # Ensure Flink JAR is built
    local flink_jar="cohort-flink-job/target/cohort-flink-job-1.0.0-SNAPSHOT.jar"
    
    if [ ! -f "$flink_jar" ]; then
        error "Flink JAR not found at $flink_jar"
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
    
    # Wait a bit for Flink to fully initialize
    step "Waiting for Flink to fully initialize..."
    sleep 5
    
    log "Flink cluster started"
}

# Upload Flink JAR to Flink cluster
upload_flink_jar() {
    step "Uploading latest Flink JAR to Flink cluster..."
    
    local flink_jar="cohort-flink-job/target/cohort-flink-job-1.0.0-SNAPSHOT.jar"
    
    if [ ! -f "$flink_jar" ]; then
        error "Flink JAR not found: $flink_jar"
        return 1
    fi
    
    # Use absolute path for the JAR file
    local abs_jar_path="$(cd "$(dirname "$flink_jar")" && pwd)/$(basename "$flink_jar")"
    
    # Check if JAR already exists in Flink
    step "Checking for existing Flink JARs..."
    local existing_jars=$(curl -s "http://localhost:8081/jars" 2>&1)
    local jar_name=$(basename "$flink_jar")
    
    if echo "$existing_jars" | grep -q "cohort-flink-job"; then
        log "Flink JAR already uploaded"
        # Extract and log the JAR ID
        local jar_id=$(echo "$existing_jars" | jq -r '.files[] | select(.name | contains("cohort-flink-job")) | .id' 2>/dev/null || echo "unknown")
        log "Existing JAR ID: $jar_id"
    else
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
                log "JAR already exists in Flink (upload skipped)"
                upload_success=true
                break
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
    fi
    
    log "Flink JAR ready for job deployment"
}

# Start UI (depends on application services)
start_ui() {
    step "Starting Cohort UI (depends on application services)..."
    $DOCKER_COMPOSE up -d cohort-ui kafka-ui
    
    # Wait a bit for UI to be ready
    sleep 5
    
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
    step "Verifying schemas..."
    local schemas=$(curl -s "http://localhost:8085/subjects" 2>/dev/null)
    local required_schemas=("bill-payment-value" "reward-redemption-value" "referral-completed-value" "game-event-value" "cohort-engine.membership-changes-value")
    
    for schema in "${required_schemas[@]}"; do
        if echo "$schemas" | grep -q "$schema"; then
            log "Schema '$schema' is registered"
        else
            error "Schema '$schema' is missing"
            all_ready=false
        fi
    done
    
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
    step "Verifying service health..."
    local services=(
        "http://localhost:8080/actuator/health:Cohort Admin"
        "http://localhost:8083/actuator/health:Query API"
        "http://localhost:8084/actuator/health:Job Orchestrator"
        "http://localhost:8090/actuator/health:Event Simulator"
    )
    
    for service_info in "${services[@]}"; do
        IFS=':' read -r url name <<< "$service_info"
        if curl -sf "$url" > /dev/null 2>&1; then
            log "$name is healthy"
        else
            error "$name is not healthy"
            all_ready=false
        fi
    done
    
    if [ "$all_ready" = true ]; then
        log "All bootstrap data verified"
        return 0
    else
        error "Some bootstrap data is missing or services are unhealthy"
        return 1
    fi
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
        "Cohort Admin:8080:http://localhost:8080/actuator/health"
        "Query API:8083:http://localhost:8083/actuator/health"
        "Job Orchestrator:8084:http://localhost:8084/actuator/health"
        "Event Simulator:8090:http://localhost:8090/actuator/health"
        "Flink Dashboard:8081:http://localhost:8081/overview"
        "Schema Registry:8085:http://localhost:8085/subjects"
        "Kafka UI:8089:http://localhost:8089"
        "UI:3000:http://localhost:3000"
    )
    
    for service_info in "${services[@]}"; do
        IFS=':' read -r name port url <<< "$service_info"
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
        build_all_modules
        start_infrastructure
        start_kafka
        start_schema_registry
        register_schemas
        start_application_services
        start_flink_cluster
        upload_flink_jar
        start_ui
        log "Fresh deployment complete!"
    elif [ "$mode" == "resume" ]; then
        info "Resuming from last state..."
        # Build to ensure latest code is used
        build_all_modules
        start_infrastructure
        start_kafka
        start_schema_registry
        # Register schemas in case they were deleted
        register_schemas
        start_application_services
        start_flink_cluster
        upload_flink_jar
        start_ui
        log "Services resumed!"
    else
        error "Invalid mode: $mode"
        echo ""
        echo "Usage: $0 [fresh|resume] [-y|--yes]"
        echo ""
        echo "Modes:"
        echo "  fresh   - Start with clean state (removes all data, builds latest code)"
        echo "  resume  - Start from last state (preserves data, builds latest code)"
        echo ""
        echo "Options:"
        echo "  -y, --yes  - Skip confirmation prompt (for fresh mode)"
        echo ""
        echo "Examples:"
        echo "  $0 fresh        # Fresh start with confirmation"
        echo "  $0 fresh -y     # Fresh start without confirmation"
        echo "  $0 resume       # Resume from last state"
        echo ""
        exit 1
    fi
    
    # Wait for services to stabilize
    step "Waiting for all services to stabilize..."
    sleep 10
    
    # Verify bootstrap data and readiness
    if verify_bootstrap_data; then
        log "Setup verified and ready!"
    else
        warn "Setup completed but some verifications failed"
        warn "Please check the service status below"
    fi
    
    show_status
    
    echo ""
    log "Setup complete! Access the UI at http://localhost:3000"
    echo ""
}

# Run main function
main "$@"
