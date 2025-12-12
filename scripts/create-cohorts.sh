#!/bin/bash

# Create sample cohorts for demo

BASE_URL="${COHORT_ADMIN_URL:-http://localhost:8080}"

echo "Creating cohorts at $BASE_URL..."

# 1. Power Payers - 3+ successful payments >= 50K in 5 min
echo ""
echo "1. Creating power-payers cohort..."
curl -s -X POST "$BASE_URL/api/v1/cohorts" \
    -H "Content-Type: application/json" \
    -d '{
        "name": "power-payers",
        "description": "Users with 3+ successful payments totaling >= 50K in 5 minutes",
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
    }' | python3 -m json.tool 2>/dev/null

# 2. High Spenders - Single payment >= 1 Lakh
echo ""
echo "2. Creating high-spenders cohort..."
curl -s -X POST "$BASE_URL/api/v1/cohorts" \
    -H "Content-Type: application/json" \
    -d '{
        "name": "high-spenders",
        "description": "Users with any single payment >= 1 Lakh in 10 min window",
        "rule": {
            "window": { "type": "tumbling", "size": 10, "unit": "minutes" },
            "groups": [{
                "event": "bill_payment",
                "filter": [{ "field": "status", "op": "=", "value": "success" }],
                "having": [
                    { "fn": "max", "field": "amount", "op": ">=", "value": 100000 }
                ]
            }]
        },
        "ttlSeconds": 1800
    }' | python3 -m json.tool 2>/dev/null

# 3. Reward Hunters - 5+ redemptions in 10 min
echo ""
echo "3. Creating reward-hunters cohort..."
curl -s -X POST "$BASE_URL/api/v1/cohorts" \
    -H "Content-Type: application/json" \
    -d '{
        "name": "reward-hunters",
        "description": "Users with 5+ reward redemptions in 10 minutes",
        "rule": {
            "window": { "type": "tumbling", "size": 10, "unit": "minutes" },
            "groups": [{
                "event": "reward_redemption",
                "having": [
                    { "fn": "count", "op": ">=", "value": 5 }
                ]
            }]
        },
        "ttlSeconds": 900
    }' | python3 -m json.tool 2>/dev/null

# 4. Game Enthusiasts - 10+ game events in 15 min
echo ""
echo "4. Creating game-enthusiasts cohort..."
curl -s -X POST "$BASE_URL/api/v1/cohorts" \
    -H "Content-Type: application/json" \
    -d '{
        "name": "game-enthusiasts",
        "description": "Users with 10+ game plays in 15 minutes",
        "rule": {
            "window": { "type": "tumbling", "size": 15, "unit": "minutes" },
            "groups": [{
                "event": "game_event",
                "having": [
                    { "fn": "count", "op": ">=", "value": 10 }
                ]
            }]
        },
        "ttlSeconds": 1200
    }' | python3 -m json.tool 2>/dev/null

# 5. Referral Champions - 3+ completed referrals (permanent)
echo ""
echo "5. Creating referral-champions cohort..."
curl -s -X POST "$BASE_URL/api/v1/cohorts" \
    -H "Content-Type: application/json" \
    -d '{
        "name": "referral-champions",
        "description": "Users with 3+ completed referrals in 1 hour",
        "rule": {
            "window": { "type": "tumbling", "size": 1, "unit": "hours" },
            "groups": [{
                "event": "referral_completed",
                "filter": [{ "field": "status", "op": "=", "value": "completed" }],
                "having": [
                    { "fn": "count", "op": ">=", "value": 3 }
                ]
            }]
        }
    }' | python3 -m json.tool 2>/dev/null

echo ""
echo "Done! Listing all cohorts:"
curl -s "$BASE_URL/api/v1/cohorts" | python3 -m json.tool 2>/dev/null

