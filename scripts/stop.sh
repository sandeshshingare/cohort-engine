#!/bin/bash

# Cohort Engine Stop Script
# Stops all Docker containers gracefully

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

# Detect docker-compose command
if docker compose version &> /dev/null; then
    DOCKER_COMPOSE="docker compose"
else
    DOCKER_COMPOSE="docker-compose"
fi

# Check if Docker is running
check_docker() {
    if ! docker ps &> /dev/null; then
        error "Docker daemon is not running"
        exit 1
    fi
}

# Show running containers
show_status() {
    step "Current container status:"
    $DOCKER_COMPOSE ps 2>/dev/null || true
    echo ""
}

# Stop local dev servers
stop_local_dev() {
    step "Checking for local development servers..."
    
    local found_dev_server=false
    
    # Find all node/vite processes related to cohort-ui
    local dev_pids=$(ps aux | grep -E "[n]ode.*vite|[n]pm.*dev" 2>/dev/null | grep -i "cohort-ui\|vite" 2>/dev/null | awk '{print $2}' | sort -u | tr '\n' ' ' || true)
    
    # Also check for processes listening on port 3000 that are node processes
    local port_pids=$(lsof -ti :3000 2>/dev/null || true)
    if [ -n "$port_pids" ]; then
        for pid in $port_pids; do
            # Check if it's a node process (not a browser)
            local cmd=$(ps -p $pid -o comm= 2>/dev/null || echo "")
            if [[ "$cmd" == "node" ]] || [[ "$cmd" == *"node"* ]]; then
                # Add to list if not already there
                if ! echo "$dev_pids" | grep -q "$pid"; then
                    dev_pids="$dev_pids$pid "
                fi
            fi
        done
    fi
    
    # Remove duplicates and kill processes
    dev_pids=$(echo "$dev_pids" | tr ' ' '\n' | sort -u | tr '\n' ' ')
    
    if [ -n "$dev_pids" ]; then
        info "Found local dev server processes, stopping..."
        for pid in $dev_pids; do
            if kill -0 $pid 2>/dev/null; then
                kill $pid 2>/dev/null || true
            fi
        done
        sleep 1
        # Force kill if still running
        for pid in $dev_pids; do
            if kill -0 $pid 2>/dev/null; then
                kill -9 $pid 2>/dev/null || true
            fi
        done
        log "Local dev servers stopped"
        found_dev_server=true
    fi
    
    if [ "$found_dev_server" = false ]; then
        info "No local dev servers found"
    fi
}

# Cancel running Flink jobs before stopping
cleanup_flink_jobs() {
    step "Checking for running Flink jobs..."
    
    # Check if Flink is accessible
    if ! curl -sf "http://localhost:8081/overview" > /dev/null 2>&1; then
        info "Flink not accessible, skipping job cleanup"
        return 0
    fi
    
    # Get running jobs
    local jobs=$(curl -s "http://localhost:8081/jobs" 2>/dev/null)
    if echo "$jobs" | grep -q '"status":"RUNNING"'; then
        warn "Found running Flink jobs, cancelling..."
        local job_ids=$(echo "$jobs" | grep -o '"jid":"[^"]*"' | cut -d'"' -f4 || true)
        
        for job_id in $job_ids; do
            info "Cancelling job: $job_id"
            curl -X PATCH "http://localhost:8081/jobs/$job_id?mode=cancel" 2>/dev/null || true
        done
        
        sleep 2
        log "Flink jobs cancelled"
    else
        info "No running Flink jobs to clean up"
    fi
}

# List running services
list_running_services() {
    step "Checking running services..."
    
    local running_count=0
    local services=(
        "cohort-admin"
        "cohort-job-orchestrator"
        "cohort-membership-consumer"
        "cohort-query-api"
        "cohort-event-simulator"
        "cohort-ui"
        "flink-jobmanager"
        "flink-taskmanager"
        "prometheus"
        "grafana"
        "redis-exporter"
        "postgres-exporter"
        "kafka-exporter"
        "kafka-ui"
        "kafka"
        "schema-registry"
        "postgres"
        "redis"
        "zookeeper"
    )
    
    echo ""
    info "Service Status:"
    for service in "${services[@]}"; do
        if docker ps --format '{{.Names}}' | grep -q "^cohort-$service$\|^$service$"; then
            echo -e "  ${GREEN}●${NC} $service"
            running_count=$((running_count + 1))
        else
            echo -e "  ${RED}○${NC} $service"
        fi
    done
    echo ""
    
    if [ $running_count -gt 0 ]; then
        info "Found $running_count running services"
    else
        warn "No services currently running"
    fi
    
    return $running_count
}

# Stop all services
stop_services() {
    step "Stopping all Cohort Engine services..."
    
    # List what's running
    list_running_services || true
    
    # Cleanup Flink jobs first
    cleanup_flink_jobs
    
    # Stop local dev servers
    stop_local_dev
    
    # Stop Docker containers
    if $DOCKER_COMPOSE ps -q | grep -q .; then
        step "Stopping Docker containers..."
        $DOCKER_COMPOSE stop
        log "All Docker services stopped"
        
        # Show final count
        echo ""
        local stopped_count=$(docker ps -a --format '{{.Names}}' | grep -c "^cohort-" || echo "0")
        info "Stopped $stopped_count containers"
    else
        warn "No running Docker containers found"
    fi
}

# Remove containers (optional)
remove_containers() {
    step "Removing stopped containers..."
    
    if $DOCKER_COMPOSE ps -a -q | grep -q .; then
        local container_count=$(docker ps -a --format '{{.Names}}' | grep -c "^cohort-" || echo "0")
        $DOCKER_COMPOSE down
        log "Removed $container_count containers"
    else
        warn "No containers found"
    fi
}

# Remove volumes (optional, destructive)
remove_volumes() {
    step "Removing volumes (this will delete all data)..."
    
    # List volumes that will be deleted
    info "The following volumes will be deleted:"
    echo "  • postgres_data (PostgreSQL database)"
    echo "  • redis_data (Redis cache)"
    echo "  • prometheus_data (Metrics history)"
    echo "  • grafana_data (Dashboards & settings)"
    echo "  • flink_checkpoints (Flink checkpoints)"
    echo "  • flink_savepoints (Flink savepoints)"
    echo ""
    
    read -p "Are you sure you want to delete all data? (yes/no): " confirm
    if [[ "$confirm" == "yes" ]]; then
        local volume_count=$(docker volume ls --format '{{.Name}}' | grep -c "cohort-engine" || echo "0")
        $DOCKER_COMPOSE down -v
        log "Removed $volume_count volumes (all data deleted)"
    else
        warn "Volume removal cancelled"
    fi
}

# Main execution
main() {
    local mode=${1:-stop}
    
    check_docker
    
    case "$mode" in
        stop)
            show_status
            stop_services
            echo ""
            log "✓ Services stopped successfully"
            info "Data preserved. Use './scripts/start.sh resume' to restart."
            ;;
        down)
            show_status
            stop_services
            remove_containers
            echo ""
            log "✓ Containers removed successfully"
            info "Volumes preserved. Use './scripts/start.sh resume' to restart."
            ;;
        clean)
            show_status
            stop_services
            remove_containers
            remove_volumes
            echo ""
            log "✓ Complete cleanup finished"
            info "All data deleted. Use './scripts/start.sh fresh' for a clean start."
            ;;
        *)
            echo "Usage: $0 [stop|down|clean]"
            echo ""
            echo "Options:"
            echo "  stop   - Stop all services (default, preserves containers & data)"
            echo "  down   - Stop and remove containers (preserves volumes/data)"
            echo "  clean  - Stop, remove containers and volumes (deletes all data)"
            echo ""
            echo "Services stopped (19 total):"
            echo "  • Application: cohort-admin, job-orchestrator, membership-consumer,"
            echo "                 query-api, event-simulator"
            echo "  • Processing:  flink-jobmanager, flink-taskmanager"
            echo "  • Monitoring:  prometheus, grafana, redis-exporter,"
            echo "                 postgres-exporter, kafka-exporter"
            echo "  • Frontend:    cohort-ui, kafka-ui"
            echo "  • Infra:       kafka, schema-registry, postgres, redis, zookeeper"
            echo ""
            echo "Features:"
            echo "  • Cancels running Flink jobs before stopping"
            echo "  • Stops local dev servers (npm/vite)"
            echo "  • Shows detailed service status"
            echo "  • Confirms before deleting data"
            echo ""
            echo "Examples:"
            echo "  $0        # Stop services (same as 'stop')"
            echo "  $0 stop   # Stop all services, keep everything"
            echo "  $0 down   # Stop and remove containers, keep volumes"
            echo "  $0 clean  # Complete cleanup (prompts for confirmation)"
            exit 1
            ;;
    esac
}

main "$@"

