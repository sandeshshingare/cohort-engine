#!/bin/bash

# Register Avro schemas with Schema Registry

SCHEMA_REGISTRY_URL="${SCHEMA_REGISTRY_URL:-http://localhost:8085}"
SCRIPTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SCHEMAS_DIR="$(dirname "$SCRIPTS_DIR")/schemas"

echo "Registering schemas at $SCHEMA_REGISTRY_URL..."

register_schema() {
    local subject="$1"
    local schema_file="$2"
    
    if [ ! -f "$schema_file" ]; then
        echo "ERROR: Schema file not found: $schema_file"
        return 1
    fi
    
    # Escape the schema for JSON payload
    local schema=$(cat "$schema_file" | jq -c '.')
    local payload=$(jq -n --arg schema "$schema" '{"schema": $schema}')
    
    echo "Registering: $subject"
    
    response=$(curl -s -X POST "$SCHEMA_REGISTRY_URL/subjects/$subject/versions" \
        -H "Content-Type: application/vnd.schemaregistry.v1+json" \
        -d "$payload")
    
    if echo "$response" | grep -q '"id"'; then
        echo "  ✓ Registered with ID: $(echo "$response" | jq -r '.id')"
    else
        echo "  ✗ Failed: $response"
    fi
}

# Wait for Schema Registry
echo "Waiting for Schema Registry..."
for i in {1..30}; do
    if curl -s "$SCHEMA_REGISTRY_URL/subjects" > /dev/null 2>&1; then
        echo "Schema Registry is ready"
        break
    fi
    sleep 2
done

# Register event schemas (value schemas for Kafka topics)
register_schema "bill-payment-value" "$SCHEMAS_DIR/bill_payment.avsc"
register_schema "reward-redemption-value" "$SCHEMAS_DIR/reward_redemption.avsc"
register_schema "referral-completed-value" "$SCHEMAS_DIR/referral_completed.avsc"
register_schema "game-event-value" "$SCHEMAS_DIR/game_event.avsc"
register_schema "cohort-engine.membership-changes-value" "$SCHEMAS_DIR/membership_change.avsc"

echo ""
echo "Listing registered subjects:"
curl -s "$SCHEMA_REGISTRY_URL/subjects" | jq '.'

