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

# Stop all services
stop_services() {
    step "Stopping all Cohort Engine services..."
    
    # Stop local dev servers first
    stop_local_dev
    
    # Stop Docker containers
    if $DOCKER_COMPOSE ps -q | grep -q .; then
        $DOCKER_COMPOSE stop
        log "All Docker services stopped"
    else
        warn "No running Docker containers found"
    fi
}

# Remove containers (optional)
remove_containers() {
    step "Removing containers..."
    
    if $DOCKER_COMPOSE ps -a -q | grep -q .; then
        $DOCKER_COMPOSE down
        log "Containers removed"
    else
        warn "No containers found"
    fi
}

# Remove volumes (optional, destructive)
remove_volumes() {
    step "Removing volumes (this will delete all data)..."
    
    read -p "Are you sure you want to delete all data? (yes/no): " confirm
    if [[ "$confirm" == "yes" ]]; then
        $DOCKER_COMPOSE down -v
        log "Volumes removed"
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
            info "Services stopped. Use './scripts/start.sh resume' to restart."
            ;;
        down)
            show_status
            stop_services
            remove_containers
            info "Containers removed. Use './scripts/start.sh resume' to restart."
            ;;
        clean)
            show_status
            stop_services
            remove_containers
            remove_volumes
            info "All containers and volumes removed. Use './scripts/start.sh fresh' for a clean start."
            ;;
        *)
            echo "Usage: $0 [stop|down|clean]"
            echo ""
            echo "Options:"
            echo "  stop   - Stop all services including local dev servers (default, preserves data)"
            echo "  down   - Stop and remove containers (preserves volumes)"
            echo "  clean  - Stop, remove containers and volumes (deletes all data)"
            echo ""
            echo "Note: This script stops both Docker containers and local development servers"
            echo "      (e.g., npm run dev, Vite dev server) if they are running."
            echo ""
            echo "Examples:"
            echo "  $0        # Stop services (same as 'stop')"
            echo "  $0 stop   # Stop services and local dev servers"
            echo "  $0 down   # Stop and remove containers"
            echo "  $0 clean  # Stop, remove containers and volumes"
            exit 1
            ;;
    esac
}

main "$@"

